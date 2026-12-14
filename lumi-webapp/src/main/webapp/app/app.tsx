import 'react-toastify/dist/ReactToastify.css';
import './app.scss';
import './tailwind.css';
import 'app/config/dayjs';

import React, { useEffect, useState } from 'react';
import { Card } from 'react-bootstrap';
import { BrowserRouter } from 'react-router';

import { ToastContainer } from 'react-toastify';

import { useAppDispatch, useAppSelector } from 'app/config/store';
import AppRoutes from 'app/routes';
import { ACCESS_TOKEN_KEY } from 'app/shared/api/auth.api';
import { hasAnyAuthority } from 'app/shared/auth/private-route';
import ErrorBoundary from 'app/shared/error/error-boundary';
import { Authority } from 'app/shared/jhipster/constants';
import Footer from 'app/shared/layout/footer/footer';
import Header from 'app/shared/layout/header/header';
import { getProfile } from 'app/shared/reducers/application-profile';
import { getSession } from 'app/shared/reducers/authentication';
import { PageTitleUpdater } from './shared/util/page-title';

const baseHref = document.querySelector('base')!.getAttribute('href')!.replace(/\/$/, '');

export const App = () => {
  const dispatch = useAppDispatch();
  const [sessionReady, setSessionReady] = useState(false);

  useEffect(() => {
    let mounted = true;
    const syncSession = (event: StorageEvent) => {
      if (event.storageArea === window.localStorage && (event.key === ACCESS_TOKEN_KEY || event.key === null)) {
        dispatch(getSession());
      }
    };
    window.addEventListener('storage', syncSession);
    void dispatch(getSession()).finally(() => {
      if (mounted) {
        setSessionReady(true);
        dispatch(getProfile());
      }
    });
    return () => {
      mounted = false;
      window.removeEventListener('storage', syncSession);
    };
  }, [dispatch]);

  const currentLocale = useAppSelector(state => state.locale.currentLocale);
  const isAuthenticated = useAppSelector(state => state.authentication.isAuthenticated);
  const isAdmin = useAppSelector(state => hasAnyAuthority(state.authentication.account.authorities, [Authority.ADMIN]));
  const ribbonEnv = useAppSelector(state => state.applicationProfile.ribbonEnv);
  const isInProduction = useAppSelector(state => state.applicationProfile.inProduction);

  if (!sessionReady) return <div role="status">Đang kiểm tra phiên đăng nhập…</div>;

  const paddingTop = '66px';
  return (
    <BrowserRouter basename={baseHref}>
      <PageTitleUpdater />
      <div className="app-container" style={{ paddingTop }}>
        <ToastContainer position="top-left" className="toastify-container" toastClassName="toastify-toast" />
        <ErrorBoundary>
          <Header
            isAuthenticated={isAuthenticated}
            isAdmin={isAdmin}
            currentLocale={currentLocale}
            ribbonEnv={ribbonEnv}
            isInProduction={isInProduction}
          />
        </ErrorBoundary>
        <div className="container-fluid view-container" id="app-view-container">
          <Card className="jh-card">
            <ErrorBoundary>
              <AppRoutes />
            </ErrorBoundary>
          </Card>
          <Footer />
        </div>
      </div>
    </BrowserRouter>
  );
};

export default App;
