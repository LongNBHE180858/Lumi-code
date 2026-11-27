import React, { useEffect, useState } from 'react';
import { Button, Col, Row } from 'react-bootstrap';
import { Translate, ValidatedField, ValidatedForm, isEmail, translate } from 'react-jhipster';
import { Link, useNavigate } from 'react-router';
import { ArrowLeft, Save } from 'lucide-react';

import { useAppDispatch, useAppSelector } from 'app/config/store';
import { languages, locales } from 'app/config/translation';
import { Authority } from 'app/shared/jhipster/constants';

import { createUser, getRoles, reset } from './user-management.reducer';
import { getManagedRoleLabel, MANAGED_ROLES } from './user-role';

const DEFAULT_FORM_VALUES = { businessRole: Authority.STUDENT };

export const UserManagementCreate = () => {
  const dispatch = useAppDispatch();

  const navigate = useNavigate();
  const [selectedRole, setSelectedRole] = useState<Authority>(Authority.STUDENT);

  useEffect(() => {
    dispatch(reset());
    dispatch(getRoles());
    return () => {
      dispatch(reset());
    };
  }, [dispatch]);

  const handleClose = () => {
    navigate('/admin/user-management');
  };

  const saveUser = values => {
    const {
      businessRole,
      instructorPhoneNumber,
      instructorBirthDate,
      instructorSchoolName,
      instructorGradeLevel,
      instructorMath,
      instructorHistory,
      instructorYearsOfExperience,
      instructorBio,
      ...userValues
    } = values;
    const payload = {
      ...userValues,
      authorities: [Authority.USER, businessRole],
      ...(businessRole === Authority.INSTRUCTOR
        ? {
            instructorProfile: {
              phoneNumber: instructorPhoneNumber?.trim(),
              birthDate: instructorBirthDate,
              schoolName: instructorSchoolName?.trim() || null,
              gradeLevel: Number(instructorGradeLevel),
              subjects: [instructorMath && 'Toán học', instructorHistory && 'Lịch sử'].filter(Boolean),
              yearsOfExperience: instructorYearsOfExperience ? Number(instructorYearsOfExperience) : null,
              bio: instructorBio?.trim() || null,
            },
          }
        : {}),
    };
    dispatch(createUser(payload));
  };

  const loading = useAppSelector(state => state.userManagement.loading);
  const updating = useAppSelector(state => state.userManagement.updating);
  const updateSuccess = useAppSelector(state => state.userManagement.updateSuccess);
  const authorities = useAppSelector(state => state.userManagement.authorities);
  const availableRoles = MANAGED_ROLES.filter(role => role !== Authority.ADMIN && authorities.includes(role));

  // Navigate back only once the request has completed, otherwise a concurrent request may observe a stale state.
  useEffect(() => {
    if (updateSuccess) {
      handleClose();
    }
  }, [updateSuccess]);

  return (
    <div className="admin-user-management admin-user-form">
      <Row className="justify-content-center">
        <Col md="8">
          <h1 data-cy="UserManagementCreateUpdateHeading">
            <Translate contentKey="userManagement.home.createLabel">Create a new user</Translate>
          </h1>
        </Col>
      </Row>
      <Row className="justify-content-center">
        <Col md="8">
          {loading ? (
            <p>Loading...</p>
          ) : (
            <ValidatedForm mode="all" onSubmit={saveUser} defaultValues={DEFAULT_FORM_VALUES} className="admin-user-create-grid">
              <div className="admin-user-create-section">
                <h2>Thông tin tài khoản</h2>
                <p>Nhập thông tin đăng nhập và chọn vai trò cho tài khoản mới.</p>
              </div>
              <ValidatedField
                type="text"
                name="login"
                className="admin-user-required-field admin-user-create-wide"
                data-cy="login"
                label={translate('userManagement.login')}
                validate={{
                  required: {
                    value: true,
                    message: translate('register.messages.validate.login.required'),
                  },
                  pattern: {
                    value: /^[a-zA-Z0-9!$&*+=?^_`{|}~.-]+@[a-zA-Z0-9-]+(?:\\.[a-zA-Z0-9-]+)*$|^[_.@A-Za-z0-9-]+$/,
                    message: translate('register.messages.validate.login.pattern'),
                  },
                  minLength: {
                    value: 1,
                    message: translate('register.messages.validate.login.minlength'),
                  },
                  maxLength: {
                    value: 50,
                    message: translate('register.messages.validate.login.maxlength'),
                  },
                }}
              />
              <ValidatedField
                type="text"
                name="firstName"
                data-cy="firstName"
                label={translate('userManagement.firstName')}
                validate={{
                  required: { value: selectedRole === Authority.INSTRUCTOR, message: 'Vui lòng nhập tên giảng viên.' },
                  maxLength: {
                    value: 50,
                    message: translate('entity.validation.maxlength', { max: 50 }),
                  },
                }}
              />
              <ValidatedField
                type="text"
                name="lastName"
                data-cy="lastName"
                label={translate('userManagement.lastName')}
                validate={{
                  required: { value: selectedRole === Authority.INSTRUCTOR, message: 'Vui lòng nhập họ giảng viên.' },
                  maxLength: {
                    value: 50,
                    message: translate('entity.validation.maxlength', { max: 50 }),
                  },
                }}
              />
              <ValidatedField
                name="email"
                className="admin-user-required-field admin-user-create-wide"
                data-cy="email"
                label={translate('global.form.email.label')}
                placeholder={translate('global.form.email.placeholder')}
                type="email"
                validate={{
                  required: {
                    value: true,
                    message: translate('global.messages.validate.email.required'),
                  },
                  minLength: {
                    value: 5,
                    message: translate('global.messages.validate.email.minlength'),
                  },
                  maxLength: {
                    value: 254,
                    message: translate('global.messages.validate.email.maxlength'),
                  },
                  validate: v => isEmail(v) || translate('global.messages.validate.email.invalid'),
                }}
              />
              <ValidatedField type="select" name="langKey" data-cy="langKey" label={translate('userManagement.langKey')}>
                {locales.map(locale => (
                  <option value={locale} key={locale}>
                    {languages[locale].name}
                  </option>
                ))}
              </ValidatedField>
              <ValidatedField
                type="select"
                name="businessRole"
                data-cy="businessRole"
                label={translate('userManagement.businessRole')}
                onChange={event => setSelectedRole(event.target.value as Authority)}
              >
                {availableRoles.map(role => (
                  <option value={role} key={role}>
                    {getManagedRoleLabel(role)}
                  </option>
                ))}
              </ValidatedField>
              {selectedRole === Authority.INSTRUCTOR && (
                <div className="admin-user-create-section" data-cy="instructorProfileSection">
                  <h2>Hồ sơ giảng viên</h2>
                  <p>Bổ sung thông tin cá nhân và chuyên môn của giảng viên.</p>
                </div>
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField
                  type="text"
                  name="instructorPhoneNumber"
                  label="Số điện thoại"
                  className="admin-user-required-field"
                  validate={{
                    required: { value: true, message: 'Vui lòng nhập số điện thoại.' },
                    maxLength: { value: 20, message: 'Tối đa 20 ký tự.' },
                  }}
                />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField
                  type="date"
                  name="instructorBirthDate"
                  label="Ngày sinh"
                  className="admin-user-required-field"
                  validate={{ required: { value: true, message: 'Vui lòng chọn ngày sinh.' } }}
                />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField
                  type="text"
                  name="instructorSchoolName"
                  label="Đơn vị công tác / Trường giảng dạy"
                  validate={{ maxLength: { value: 255, message: 'Tối đa 255 ký tự.' } }}
                />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField
                  type="select"
                  name="instructorGradeLevel"
                  label="Khối lớp phụ trách chính"
                  className="admin-user-required-field"
                  validate={{ required: { value: true, message: 'Vui lòng chọn khối lớp.' } }}
                >
                  <option value="">-- Chọn khối lớp --</option>
                  {Array.from({ length: 9 }, (_, index) => index + 1).map(grade => (
                    <option key={grade} value={grade}>
                      Lớp {grade}
                    </option>
                  ))}
                </ValidatedField>
              )}
              {selectedRole === Authority.INSTRUCTOR && <div className="admin-user-create-subject-label">Môn học giảng dạy chính</div>}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField type="checkbox" check name="instructorMath" label="Toán học" className="admin-user-subject-option" />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField type="checkbox" check name="instructorHistory" label="Lịch sử" className="admin-user-subject-option" />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField type="number" name="instructorYearsOfExperience" label="Số năm kinh nghiệm giảng dạy" min={0} />
              )}
              {selectedRole === Authority.INSTRUCTOR && (
                <ValidatedField
                  inputTag="textarea"
                  name="instructorBio"
                  label="Giới thiệu ngắn / Phương pháp giảng dạy"
                  className="admin-user-create-wide"
                  rows={3}
                />
              )}
              {availableRoles.length === 0 && <p className="admin-user-role-unavailable">{translate('userManagement.rolesUnavailable')}</p>}
              <div className="admin-user-form-actions">
                <Button
                  as={Link as any}
                  to="/admin/user-management"
                  replace
                  variant="light"
                  className="admin-user-button admin-user-button-secondary"
                  data-cy="entityCreateCancelButton"
                >
                  <ArrowLeft size={16} aria-hidden="true" />
                  <span>
                    <Translate contentKey="entity.action.back">Back</Translate>
                  </span>
                </Button>
                <Button
                  variant="primary"
                  className="admin-user-button admin-user-button-primary"
                  type="submit"
                  disabled={updating || availableRoles.length === 0}
                  data-cy="entityCreateSaveButton"
                >
                  <Save size={16} aria-hidden="true" />
                  <Translate contentKey="entity.action.save">Save</Translate>
                </Button>
              </div>
            </ValidatedForm>
          )}
        </Col>
      </Row>
    </div>
  );
};

export default UserManagementCreate;
