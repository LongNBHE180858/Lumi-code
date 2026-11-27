import { expect, test, type Page } from '@playwright/test';

type PackageType = 'PARENT_PERSONAL' | 'PARENT_FAMILY' | 'INSTRUCTOR_PERSONAL' | 'INSTRUCTOR_CLASS';

type PremiumPackage = {
  id: number;
  name: string;
  packageType: PackageType | null;
  price: number;
  durationDays: number;
  storageQuotaMb: number;
  aiGenerationLimit: number;
  aiLimitPeriod: string;
  maxClasses: number | null;
  coveredPeople: number | null;
  revision: number;
  available: boolean;
  needsClassification: boolean;
};

const initialPackage: PremiumPackage = {
  id: 12,
  name: 'Gói cũ',
  packageType: null,
  price: 100000,
  durationDays: 30,
  storageQuotaMb: 512,
  aiGenerationLimit: 5,
  aiLimitPeriod: 'MONTH',
  maxClasses: 1,
  coveredPeople: null,
  revision: 1,
  available: false,
  needsClassification: true,
};

const mockApi = async (page: Page, initial: PremiumPackage[] = []) => {
  let packages = [...initial];
  let nextId = 100;
  const received: { method: string; body: Record<string, unknown> }[] = [];

  await page.route('**/management/info', route => route.fulfill({ json: { activeProfiles: ['dev'] } }));
  await page.route(
    url => url.pathname.startsWith('/api/'),
    route => {
      const request = route.request();
      const { pathname } = new URL(request.url());
      const method = request.method();
      const reply = (json: unknown, status = 200, headers: Record<string, string> = {}) => route.fulfill({ status, json, headers });

      if (pathname === '/api/account') {
        return reply({ id: 1, login: 'admin', activated: true, authorities: ['ROLE_ADMIN'], langKey: 'vi' });
      }
      if (pathname === '/api/admin/premium-orders' && method === 'GET') {
        return reply({ content: [], totalElements: 0, totalPages: 0, number: 0 });
      }
      if (pathname === '/api/admin/premium-packages' && method === 'GET') {
        const url = new URL(request.url());
        const pageNumber = Number(url.searchParams.get('page') ?? 0);
        const size = Number(url.searchParams.get('size') ?? 10);
        return reply(packages.slice(pageNumber * size, (pageNumber + 1) * size), 200, { 'x-total-count': String(packages.length) });
      }
      if (pathname === '/api/admin/premium-packages' && method === 'POST') {
        const body = request.postDataJSON() as Record<string, unknown>;
        received.push({ method, body });
        const type = body.packageType as PackageType;
        const created: PremiumPackage = {
          ...(body as Omit<PremiumPackage, 'id' | 'coveredPeople' | 'revision' | 'available' | 'needsClassification'>),
          id: nextId++,
          coveredPeople: type === 'PARENT_FAMILY' ? 4 : null,
          revision: 1,
          available: false,
          needsClassification: false,
        };
        packages = [created, ...packages];
        return reply(created, 201);
      }
      const match = pathname.match(/^\/api\/admin\/premium-packages\/(\d+)(\/availability)?$/);
      if (match) {
        const id = Number(match[1]);
        const current = packages.find(item => item.id === id);
        if (!current) return reply({}, 404);
        const body = request.postDataJSON() as Record<string, unknown>;
        received.push({ method, body });
        if (method === 'PUT') {
          const type = body.packageType as PackageType;
          const revised: PremiumPackage = {
            ...(body as Omit<PremiumPackage, 'id' | 'coveredPeople' | 'revision' | 'available' | 'needsClassification'>),
            id: nextId++,
            coveredPeople: type === 'PARENT_FAMILY' ? 4 : null,
            revision: current.revision + 1,
            available: current.available,
            needsClassification: false,
          };
          packages = [revised, ...packages.filter(item => item.id !== id)];
          return reply(revised);
        }
        if (method === 'PATCH' && match[2] === '/availability') {
          const updated = { ...current, available: body.available as boolean };
          packages = packages.map(item => (item.id === id ? updated : item));
          return reply(updated);
        }
      }
      return reply({}, 404);
    },
  );

  return received;
};

test('admin xem gói và đơn trên cùng một trang', async ({ page }) => {
  await mockApi(page);
  await page.goto('/admin/premium-packages');

  await expect(page.getByRole('heading', { name: 'Gói Premium' })).toBeVisible({ timeout: 30000 });
  await expect(page.getByRole('heading', { name: 'Đơn mua Premium' })).toBeVisible();
  await expect(page.getByText('Chưa có gói Premium nào.')).toBeVisible();
  await expect(page.getByText('Chưa có đơn Premium.')).toBeVisible();
  await expect(
    page.getByRole('complementary', { name: 'Điều hướng quản trị' }).getByRole('link', { name: 'Premium', exact: true }),
  ).toHaveCount(1);

  await page.goto('/admin/premium-orders');
  await expect(page).toHaveURL(/\/admin\/premium-packages#premium-orders$/);
  await expect(page.getByRole('heading', { name: 'Đơn mua Premium' })).toBeVisible();
});

test('hai danh sách Premium phân trang độc lập, mỗi trang 10 bản ghi', async ({ page }) => {
  const packages = Array.from({ length: 11 }, (_, index) => ({ ...initialPackage, id: index + 1, name: `Gói ${index + 1}` }));
  await mockApi(page, packages);
  await page.route('**/api/admin/premium-orders?**', route => {
    const pageNumber = Number(new URL(route.request().url()).searchParams.get('page') ?? 0);
    const orders = Array.from({ length: 11 }, (_, index) => ({
      order: {
        orderId: index + 1,
        planName: 'Gói Premium',
        amount: 100000,
        status: 'PAID',
        createdAt: '2026-11-24T08:00:00Z',
        paidAt: '2026-11-24T08:01:00Z',
        entitlementExpiresAt: '2026-12-24T08:01:00Z',
      },
      buyerLogin: `parent-${index + 1}`,
      paymentReference: null,
      reviewReason: null,
    }));
    return route.fulfill({
      json: { content: orders.slice(pageNumber * 10, (pageNumber + 1) * 10), totalElements: 11, totalPages: 2, number: pageNumber },
    });
  });

  await page.goto('/admin/premium-packages');
  const packagePages = page.getByRole('navigation', { name: 'Phân trang gói Premium' });
  const orderPages = page.getByRole('navigation', { name: 'Phân trang đơn Premium' });
  await expect(page.getByText('Hiển thị 1–10 trong tổng số 11 gói.')).toBeVisible();
  await expect(page.getByText('Hiển thị 1–10 trong tổng số 11 đơn.')).toBeVisible();
  await packagePages.getByRole('button', { name: 'Trang 2' }).click();
  await expect(page.getByText('Hiển thị 11–11 trong tổng số 11 gói.')).toBeVisible();
  await expect(page.getByText('Hiển thị 1–10 trong tổng số 11 đơn.')).toBeVisible();
  await orderPages.getByRole('button', { name: 'Trang 2' }).click();
  await expect(page.getByText('Hiển thị 11–11 trong tổng số 11 đơn.')).toBeVisible();
});

test('admin thêm gói gia đình, bật bán rồi tạo phiên bản giá mới', async ({ page }) => {
  const received = await mockApi(page);
  await page.goto('/admin/premium-packages');
  await expect(page.getByRole('heading', { name: 'Gói Premium' })).toBeVisible({ timeout: 30000 });
  await page.getByRole('button', { name: 'Thêm gói' }).click();
  await expect(page.getByRole('option', { name: 'Phụ huynh cá nhân' })).toHaveCount(0);
  await page.getByLabel('Tên gói').fill('Gia đình Plus');
  await page.getByLabel('Loại gói').selectOption('PARENT_FAMILY');
  await expect(page.getByText(/Tối đa 4 người/)).toBeVisible();
  await expect(page.getByLabel('Số lớp tối đa của giảng viên')).toHaveCount(0);
  await page.getByLabel('Giá (VNĐ)').fill('150000');
  await page.getByLabel('Thời hạn (ngày)').fill('30');
  await page.getByLabel('Dung lượng mỗi người (MB)').fill('1024');
  await page.getByLabel('Lượt tạo AI mỗi người').fill('10');
  await page.getByLabel('Kỳ tính lượt AI').selectOption('MONTH');
  await page.getByRole('button', { name: 'Lưu gói' }).click();

  await expect(page.getByText('Gia đình Plus')).toBeVisible();
  await expect(page.getByText('Ngừng bán', { exact: true })).toBeVisible();
  expect(received[0]).toMatchObject({
    method: 'POST',
    body: { packageType: 'PARENT_FAMILY', maxClasses: null, price: 150000, aiLimitPeriod: 'MONTH' },
  });

  await page.getByRole('button', { name: 'Bật bán' }).click();
  await expect(page.getByText('Đang bán')).toBeVisible();
  await page.getByRole('button', { name: 'Sửa Gia đình Plus' }).click();
  await expect(page.getByLabel('Loại gói')).toBeDisabled();
  await page.getByLabel('Giá (VNĐ)').fill('200000');
  await page.getByRole('button', { name: 'Lưu gói' }).click();
  await expect(page.getByText('200.000 ₫')).toBeVisible();
  await expect(page.getByText('2', { exact: true })).toBeVisible();
  expect(received.some(value => value.method === 'PUT' && value.body.price === 200000)).toBe(true);
});

test('admin phải phân loại gói cũ trước khi bật bán', async ({ page }) => {
  await mockApi(page, [initialPackage]);
  await page.goto('/admin/premium-packages');
  await expect(page.getByText('Chưa phân loại')).toBeVisible({ timeout: 30000 });
  await expect(page.getByRole('button', { name: 'Bật bán' })).toBeDisabled();
  await page.getByRole('button', { name: 'Sửa Gói cũ' }).click();
  await expect(page.getByRole('option', { name: 'Giảng viên và một lớp' })).toHaveCount(0);
  await page.getByLabel('Loại gói').selectOption('INSTRUCTOR_PERSONAL');
  await page.getByLabel('Số lớp tối đa của giảng viên').fill('2');
  await page.getByRole('button', { name: 'Lưu gói' }).click();
  await expect(page.getByText('Giảng viên cá nhân')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Bật bán' })).toBeEnabled();
});
