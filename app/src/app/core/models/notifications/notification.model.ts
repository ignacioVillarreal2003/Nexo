export type NotificationCategory =
  | 'DELIVERY_DAILY_DIGEST'
  | 'DELIVERY_ON_DEMAND'
  | 'AUTHENTICATION_SECURITY'
  | 'SYSTEM';

export const CONFIGURABLE_NOTIFICATION_CATEGORIES: NotificationCategory[] = ['DELIVERY_DAILY_DIGEST', 'SYSTEM'];

export const MANDATORY_NOTIFICATION_CATEGORIES: NotificationCategory[] = ['DELIVERY_ON_DEMAND', 'AUTHENTICATION_SECURITY'];

export type NotificationChannel = 'IN_APP' | 'EMAIL';

export const NOTIFICATION_CHANNELS: NotificationChannel[] = ['EMAIL', 'IN_APP'];

export type NotificationSeverity = 'INFO' | 'SUCCESS' | 'WARNING' | 'ERROR';

export const NOTIFICATION_SEVERITIES: NotificationSeverity[] = [
  'INFO',
  'SUCCESS',
  'WARNING',
  'ERROR',
];

export interface AppNotification {
  readonly id: string;
  readonly createdBy: string | null;
  readonly category: NotificationCategory;
  readonly type: string;
  readonly severity: NotificationSeverity;
  readonly priority: number;
  readonly groupKey: string | null;
  readonly targetType: string | null;
  readonly targetId: string | null;
  readonly title: string;
  readonly body: string | null;
  readonly data: Record<string, string> | null;
  readonly read: boolean;
  readonly expiresAt: string | null;
  readonly createdAt: string;
}

export interface NotificationQuery {
  unreadOnly?: boolean;
  category?: string;
  type?: string;
  severity?: string;
  groupKey?: string;
  search?: string;
  from?: string;
  to?: string;
}

export interface NotificationGroup {
  readonly groupKey: string;
  readonly total: number;
  readonly unread: number;
  readonly firstAt: string;
  readonly lastAt: string;
}

export type NotificationDispatchStatus = 'PENDING' | 'SENT' | 'FAILED';

export interface NotificationDispatch {
  readonly id: string;
  readonly channel: NotificationChannel;
  readonly status: NotificationDispatchStatus;
  readonly attempts: number;
  readonly lastError: string | null;
  readonly sentAt: string | null;
  readonly failedAt: string | null;
  readonly createdAt: string;
}

export interface NotificationPreferences {
  readonly channels: Partial<Record<NotificationChannel, boolean>>;
  readonly categories: Partial<Record<string, Partial<Record<NotificationChannel, boolean>>>>;
}

export interface NotificationPreferencesUpdate {
  channels?: Partial<Record<NotificationChannel, boolean>>;
  categories?: Partial<Record<string, Partial<Record<NotificationChannel, boolean>>>>;
}

export type NotificationAuditResult = 'SUCCESS' | 'FAILURE';

export interface NotificationAuditEntry {
  readonly id: string;
  readonly userId: string | null;
  readonly userEmail: string | null;
  readonly action: string;
  readonly resourceType: string | null;
  readonly resourceId: string | null;
  readonly details: Record<string, unknown> | null;
  readonly ipAddress: string | null;
  readonly userAgent: string | null;
  readonly result: NotificationAuditResult;
  readonly requestId: string | null;
  readonly createdAt: string;
}

export interface NotificationAuditQuery {
  userId?: string;
  action?: string;
  resourceType?: string;
  resourceId?: string;
  result?: NotificationAuditResult;
  requestId?: string;
  from?: string;
  to?: string;
}
