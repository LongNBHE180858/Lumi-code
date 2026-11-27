import React, { useEffect } from 'react';
import { useLocation } from 'react-router';

import AdminLayout from '../layout/admin-layout';
import AdminPremiumPackages from './admin-premium-packages';
import AdminPremiumOrders from './admin-premium-orders';

const AdminPremiumManagement = () => {
  const { hash } = useLocation();

  useEffect(() => {
    if (hash === '#premium-orders') document.getElementById('premium-orders')?.scrollIntoView();
  }, [hash]);

  return (
    <AdminLayout>
      <main className="admin-page-content admin-premium">
        <header className="admin-premium-page-heading">
          <h1>Premium</h1>
          <p>Quản lý gói và theo dõi đơn mua.</p>
        </header>
        <AdminPremiumPackages />
        <AdminPremiumOrders />
      </main>
    </AdminLayout>
  );
};

export default AdminPremiumManagement;
