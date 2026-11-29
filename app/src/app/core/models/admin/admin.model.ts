export const ADMIN_PERMISSIONS = [
  'TOPIC_MANAGE',
  'CONTENT_REVIEW',
  'PIPELINE_READ',
  'DELIVERY_MANAGE',
  'STATISTICS_READ',
  'USER_READ',
  'AUDIT_READ',
  'NOTIFICATION_AUDIT_READ',
] as const;

export interface UserCreateRequest {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
  roles?: string[];
  active?: boolean;
  emailVerified?: boolean;
}

export interface UserPatchRequest {
  firstName?: string;
  lastName?: string;
  email?: string;
  active?: boolean;
  theme?: string;
  themeMode?: string;
  locale?: string;
}

export interface UpdateUserRolesRequest {
  roles: string[];
}

export interface UpdateUserStatusRequest {
  active: boolean;
}

export interface UserListQuery {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  active?: boolean;
  emailVerified?: boolean;
  role?: string;
  [key: string]: string | number | boolean | undefined;
}

export interface Role {
  readonly id: string;
  readonly name: string;
  readonly description: string | null;
}
