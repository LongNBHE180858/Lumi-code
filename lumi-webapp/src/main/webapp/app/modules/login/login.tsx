import './login.scss';

import React, { useState } from 'react';
import { Navigate, useLocation } from 'react-router';

import { useAppDispatch, useAppSelector } from 'app/config/store';
import { login, resetTwoFactor } from 'app/shared/reducers/authentication';

import { Authority } from 'app/shared/jhipster/constants';
import { HeroSection } from './hero-section';
import { LoginForm } from './login-form';
import { TwoFactorModal } from './two-factor-modal';
import type { LoginSessionOptions } from 'app/shared/api/auth.api';

type PendingLogin = { username: string; password: string; rememberMe: boolean; options: LoginSessionOptions };

export const Login: React.FC = () => {
  const dispatch = useAppDispatch();
  const isAuthenticated = useAppSelector(state => state.authentication.isAuthenticated);
  const account = useAppSelector(state => state.authentication.account);
  const loginError = useAppSelector(state => state.authentication.loginError);
  const loading = useAppSelector(state => state.authentication.loading);
  const errorMessage = useAppSelector(state => state.authentication.errorMessage);
  const twoFactorRequired = useAppSelector(state => state.authentication.twoFactorRequired);
  const twoFactorEmail = useAppSelector(state => state.authentication.twoFactorEmail);
  const twoFactorChallengeId = useAppSelector(state => state.authentication.twoFactorChallengeId);
  const pageLocation = useLocation();

  const [rememberMeState, setRememberMeState] = useState(false);
  const [pendingLogin, setPendingLogin] = useState<PendingLogin | null>(null);
  const [sessionConflict, setSessionConflict] = useState<'browser' | 'remote' | null>(null);
  const [approvedOptions, setApprovedOptions] = useState<LoginSessionOptions>({});

  const attemptLogin = async (request: PendingLogin) => {
    try {
      const result = await dispatch(login(request.username, request.password, request.rememberMe, request.options));
      setPendingLogin(null);
      setSessionConflict(null);
      setApprovedOptions(request.options);
      if (!result?.is_2fa_required) setApprovedOptions({});
    } catch (error: any) {
      if (error?.response?.status !== 409) {
        setPendingLogin(null);
        setSessionConflict(null);
        return;
      }
      const detail = String(error.response.data?.detail || error.response.data?.message || '');
      setPendingLogin(request);
      setSessionConflict(detail.includes('BROWSER_ACCOUNT_ACTIVE') ? 'browser' : 'remote');
    }
  };

  const handleLogin = (username: string, password: string, rememberMe = false) => {
    setRememberMeState(rememberMe);
    void attemptLogin({ username, password, rememberMe, options: {} });
  };

  const confirmSessionChange = () => {
    if (!pendingLogin || !sessionConflict) return;
    const options = {
      ...pendingLogin.options,
      ...(sessionConflict === 'browser' ? { switchBrowserAccount: true } : { terminateOtherSessions: true }),
    };
    setSessionConflict(null);
    void attemptLogin({ ...pendingLogin, options });
  };

  const { from, authRequiredMessage } = (pageLocation.state as {
    from?: { pathname: string; search?: string };
    authRequiredMessage?: string;
  } | null) || {
    from: { pathname: '/', search: pageLocation.search },
  };

  if (isAuthenticated) {
    const isAdmin = account.authorities?.includes(Authority.ADMIN);
    return <Navigate to={isAdmin ? '/admin/dashboard' : from || '/'} replace />;
  }

  return (
    <div className="lumi-login-page" id="login-page">
      <div className="login-main-grid">
        <HeroSection />

        <LoginForm
          handleLogin={handleLogin}
          loginError={loginError || Boolean(authRequiredMessage)}
          loading={loading}
          errorMessage={loginError ? errorMessage : authRequiredMessage || null}
        />
      </div>

      <TwoFactorModal
        isOpen={Boolean(twoFactorRequired && twoFactorEmail && twoFactorChallengeId)}
        email={twoFactorEmail || ''}
        challengeId={twoFactorChallengeId || ''}
        rememberMe={rememberMeState}
        sessionOptions={approvedOptions}
        onClose={() => dispatch(resetTwoFactor())}
      />
      {sessionConflict && (
        <div className="login-session-backdrop">
          <div className="login-session-dialog" role="dialog" aria-modal="true" aria-labelledby="login-session-title">
            <span className="login-session-icon" aria-hidden="true">
              ⌁
            </span>
            <h2 id="login-session-title">
              {sessionConflict === 'browser' ? 'Trình duyệt đang dùng tài khoản khác' : 'Tài khoản đang đăng nhập ở nơi khác'}
            </h2>
            <p>
              {sessionConflict === 'browser'
                ? 'Bạn cần đăng xuất tài khoản hiện tại trong trình duyệt này trước khi dùng tài khoản mới.'
                : 'Để đăng nhập tại đây, các phiên đang hoạt động trên trình duyệt hoặc thiết bị khác sẽ được đăng xuất.'}
            </p>
            <div className="login-session-actions">
              <button
                type="button"
                className="login-session-cancel"
                onClick={() => {
                  setSessionConflict(null);
                  setPendingLogin(null);
                }}
              >
                Hủy
              </button>
              <button type="button" className="login-session-confirm" onClick={confirmSessionChange}>
                {sessionConflict === 'browser' ? 'Đăng xuất tài khoản cũ' : 'Đăng xuất nơi khác và tiếp tục'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default Login;
