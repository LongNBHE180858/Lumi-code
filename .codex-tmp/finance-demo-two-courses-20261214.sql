DO $$
DECLARE
    v_now timestamp := timezone('UTC', clock_timestamp());
    v_paid_8d timestamp := timezone('UTC', clock_timestamp()) - interval '8 days 10 minutes';
    v_paid_7d timestamp := timezone('UTC', clock_timestamp()) - interval '7 days 10 minutes';
    v_snapshot text := jsonb_build_object(
        'schemaVersion', 3,
        'source', 'LUMI_MARKETPLACE',
        'instructorId', 4200,
        'originalPrice', 50000,
        'discountAmount', 0,
        'courseSubtotal', 50000,
        'taxAmount', 0,
        'vatAmount', 2500,
        'pitAmount', 1000,
        'instructorVatRate', 0.05,
        'instructorPitRate', 0.02,
        'withheldTaxAmount', 3500,
        'instructorBeforeTaxAmount', 40000,
        'serviceFee', 10000,
        'serviceFeeIncludesVat', true,
        'serviceFeeVatRate', 0.08,
        'serviceFeeRevenue', 9259,
        'serviceFeeVatAmount', 741,
        'finalPrice', 50000,
        'instructorSharePercent', 80,
        'platformSharePercent', 20,
        'instructorAmount', 36500,
        'platformAmount', 10000
    )::text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM jhi_user WHERE id = 3350 AND login = 'parent' AND activated) OR
       NOT EXISTS (SELECT 1 FROM jhi_user WHERE id = 4200 AND login = 'instructor' AND activated) OR
       NOT EXISTS (SELECT 1 FROM jhi_user WHERE id = 5200 AND login = 'student' AND activated) OR
       NOT EXISTS (SELECT 1 FROM parent_student_links WHERE parent_id = 3350 AND student_id = 5200 AND status = 'LINKED' AND guardian_verification_status = 'VERIFIED') THEN
        RAISE EXCEPTION 'Required parent, instructor, student, or verified link is missing';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM courses WHERE id = 4351 AND author_id = 4200 AND price = 50000 AND status = 'ACTIVE' AND is_deleted = false) THEN
        RAISE EXCEPTION 'Source course 4351 is no longer an active 50000 VND instructor course';
    END IF;

    IF EXISTS (SELECT 1 FROM orders WHERE student_id = 5200 AND course_id = 4351 AND status = 'PAID') OR
       EXISTS (SELECT 1 FROM course_enrollments WHERE student_id = 5200 AND course_id = 4351) OR
       EXISTS (SELECT 1 FROM instructor_wallets WHERE instructor_id = 4200) OR
       EXISTS (SELECT 1 FROM courses WHERE id = 900000001) OR
       EXISTS (SELECT 1 FROM orders WHERE id IN (900000011, 900000012)) OR
       EXISTS (SELECT 1 FROM payments WHERE id IN (900000021, 900000022)) OR
       EXISTS (SELECT 1 FROM course_enrollments WHERE id IN (900000031, 900000032)) OR
       EXISTS (SELECT 1 FROM instructor_wallets WHERE id = 900000041) OR
       EXISTS (SELECT 1 FROM wallet_transactions WHERE id BETWEEN 900000051 AND 900000056) THEN
        RAISE EXCEPTION 'Demo data or conflicting financial data already exists; no changes made';
    END IF;

    INSERT INTO courses (
        id, title, description, thumbnail_url, price, short_description, book_series,
        target_audience, prerequisites, learning_objectives, intro_video_url,
        valid_duration_days, access_duration_value, access_duration_unit, version,
        status, is_deleted, created_at, updated_at, storage_limit_bytes, author_id,
        subject_id, grade_id, is_system_course, semester
    )
    SELECT
        900000001, 'Khoa hoc test 50K - thue va rut tien', description, thumbnail_url,
        50000, short_description, book_series, target_audience, prerequisites,
        learning_objectives, intro_video_url, valid_duration_days,
        access_duration_value, access_duration_unit, 0, status, false,
        v_paid_7d - interval '1 day', v_now, storage_limit_bytes, author_id,
        subject_id, grade_id, false, semester
    FROM courses WHERE id = 4351;

    INSERT INTO orders (
        id, original_price, discount_amount, final_price, revenue_split_rate,
        status, idempotency_key, row_version, created_at, instructor_share_percent,
        instructor_amount, platform_amount, order_type, expires_at, paid_at,
        access_duration_value, access_duration_unit, entitlement_starts_at,
        entitlement_expires_at, entitlement_status, updated_at, pricing_snapshot,
        student_id, course_id, buyer_id
    ) VALUES
    (900000011, 50000, 0, 50000, '80/20', 'PAID', 'finance-demo-20261214-8d', 0,
     v_paid_8d - interval '5 minutes', 80, 36500, 10000, 'COURSE',
     v_paid_8d + interval '15 minutes', v_paid_8d, 60, 'DAY', v_paid_8d,
     v_paid_8d + interval '60 days', 'ACTIVE', v_now, v_snapshot, 5200, 4351, 3350),
    (900000012, 50000, 0, 50000, '80/20', 'PAID', 'finance-demo-20261214-7d', 0,
     v_paid_7d - interval '5 minutes', 80, 36500, 10000, 'COURSE',
     v_paid_7d + interval '15 minutes', v_paid_7d, 60, 'DAY', v_paid_7d,
     v_paid_7d + interval '60 days', 'ACTIVE', v_now, v_snapshot, 5200, 900000001, 3350);

    INSERT INTO payments (
        id, gateway, transaction_no, amount, status, paid_at,
        payment_reference, received_at, order_id
    ) VALUES
    (900000021, 'SEPAY', 'DEMO-FINANCE-20261214-8D', 50000, 'SUCCESS',
     v_paid_8d, 'DEMO-FINANCE-8D', v_paid_8d + interval '1 minute', 900000011),
    (900000022, 'SEPAY', 'DEMO-FINANCE-20261214-7D', 50000, 'SUCCESS',
     v_paid_7d, 'DEMO-FINANCE-7D', v_paid_7d + interval '1 minute', 900000012);

    INSERT INTO course_enrollments (
        id, progress_percent, status, enrolled_at, expires_at, updated_at,
        course_id, student_id, access_source
    ) VALUES
    (900000031, 0, 'ACTIVE', v_paid_8d, v_paid_8d + interval '60 days',
     v_now, 4351, 5200, 'PURCHASE'),
    (900000032, 0, 'ACTIVE', v_paid_7d, v_paid_7d + interval '60 days',
     v_now, 900000001, 5200, 'PURCHASE');

    INSERT INTO instructor_wallets (id, pending_amount, available_amount, row_version, instructor_id)
    VALUES (900000041, 0, 73000, 4, 4200);

    INSERT INTO wallet_transactions (
        id, type, amount, status, idempotency_key, occurred_at, balance_bucket,
        wallet_id, order_id
    ) VALUES
    (900000051, 'SALE', 36500, 'PENDING', 'sale:900000011', v_paid_8d, 'PENDING', 900000041, 900000011),
    (900000052, 'ADJUSTMENT', -36500, 'POSTED', 'release:900000051:pending', v_now, 'PENDING', 900000041, 900000011),
    (900000053, 'ADJUSTMENT', 36500, 'POSTED', 'release:900000051:available', v_now, 'AVAILABLE', 900000041, 900000011),
    (900000054, 'SALE', 36500, 'PENDING', 'sale:900000012', v_paid_7d, 'PENDING', 900000041, 900000012),
    (900000055, 'ADJUSTMENT', -36500, 'POSTED', 'release:900000054:pending', v_now, 'PENDING', 900000041, 900000012),
    (900000056, 'ADJUSTMENT', 36500, 'POSTED', 'release:900000054:available', v_now, 'AVAILABLE', 900000041, 900000012);
END $$;
