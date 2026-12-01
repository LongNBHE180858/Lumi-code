import React from 'react';
import { Translate, translate } from 'react-jhipster';
import { UsersRound } from 'lucide-react';

import MenuItem from 'app/shared/layout/menus/menu-item';

import { NavDropdown } from './menu-components';

const adminMenuItems = () => (
  <>
    <MenuItem lucideIcon={UsersRound} to="/admin/user-management">
      <Translate contentKey="global.menu.admin.userManagement">User management</Translate>
    </MenuItem>
    <MenuItem icon="flag" to="/admin/feedback" data-cy="feedbackAdminMenuItem">
      <Translate contentKey="lumiApp.feedback.home.title">Feedback Management</Translate>
    </MenuItem>
    {/* jhipster-needle-add-element-to-admin-menu - JHipster will add entities to the admin menu here */}
  </>
);

export const AdminMenu = () => (
  <NavDropdown lucideIcon={UsersRound} name={translate('global.menu.admin.main')} id="admin-menu" data-cy="adminMenu">
    {adminMenuItems()}
  </NavDropdown>
);
