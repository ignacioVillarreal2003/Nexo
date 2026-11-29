import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {NotificationApiService} from '@core/services/notification/notification-api.service';
import { PageResponse } from '@core/models/api.model';
import {
  AppNotification,
  NotificationAuditEntry,
  NotificationAuditQuery,
  NotificationPreferences,
  NotificationPreferencesUpdate,
  NotificationQuery,
} from '@core/models/notifications';

@Injectable({ providedIn: 'root' })
export class NotificationAdminService {
  private readonly api = inject(NotificationApiService);

  userNotifications(
    userId: string,
    page = 0,
    size = 10,
    query: NotificationQuery = {},
  ): Observable<PageResponse<AppNotification>> {
    return this.api.getPage<AppNotification>(`/api/v1/users/${userId}/notifications`, {
      page,
      size,
      unreadOnly: query.unreadOnly || undefined,
      category: query.category,
      severity: query.severity,
      search: query.search,
    });
  }

  userPreferences(userId: string): Observable<NotificationPreferences> {
    return this.api.get<NotificationPreferences>(`/api/v1/users/${userId}/notification-preferences`);
  }

  updateUserPreferences(
    userId: string,
    patch: NotificationPreferencesUpdate,
  ): Observable<NotificationPreferences> {
    return this.api.put<NotificationPreferences>(
      `/api/v1/users/${userId}/notification-preferences`,
      patch,
    );
  }

  auditLog(page = 0, size = 50, query: NotificationAuditQuery = {}): Observable<PageResponse<NotificationAuditEntry>> {
    return this.api.getPage<NotificationAuditEntry>('/api/v1/audit-log', {
      page,
      size,
      userId: query.userId,
      action: query.action,
      resourceType: query.resourceType,
      resourceId: query.resourceId,
      result: query.result,
      requestId: query.requestId,
      from: query.from,
      to: query.to,
    });
  }

}
