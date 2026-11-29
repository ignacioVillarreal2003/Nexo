import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AuditLogEntry, AuditLogQuery } from '@core/models/authentication';
import { PageQuery, PageResponse } from '@core/models/api.model';
import {AuthenticationApiService} from '@core/services/authentication/authentication-api.service';
import {
  Role,
  UpdateUserRolesRequest,
  UpdateUserStatusRequest,
  UserCreateRequest,
  UserListQuery,
  UserPatchRequest,
} from '@core/models/admin';
import { Session, User } from '@core/models/authentication';

@Injectable({ providedIn: 'root' })
export class AdminApiService {
  private readonly api = inject(AuthenticationApiService);

  listAuditLogs(query: AuditLogQuery): Observable<PageResponse<AuditLogEntry>> {
    return this.api.getPage<AuditLogEntry>('/api/v1/audit-logs', query);
  }

  listRoles(): Observable<Role[]> {
    return this.api.get<Role[]>('/api/v1/roles');
  }

  listUsers(query: UserListQuery): Observable<PageResponse<User>> {
    return this.api.getPage<User>('/api/v1/users', query);
  }

  getUser(id: string): Observable<User> {
    return this.api.get<User>(`/api/v1/users/${id}`);
  }

  createUser(request: UserCreateRequest): Observable<User> {
    return this.api.post<User>('/api/v1/users', request);
  }

  patchUser(id: string, request: UserPatchRequest): Observable<User> {
    return this.api.patch<User>(`/api/v1/users/${id}`, request);
  }

  deleteUser(id: string): Observable<void> {
    return this.api.delete<void>(`/api/v1/users/${id}`);
  }

  updateUserRoles(id: string, request: UpdateUserRolesRequest): Observable<User> {
    return this.api.patch<User>(`/api/v1/users/${id}/roles`, request);
  }

  updateUserStatus(id: string, request: UpdateUserStatusRequest): Observable<User> {
    return this.api.patch<User>(`/api/v1/users/${id}/status`, request);
  }

  setUserPassword(id: string, newPassword: string): Observable<void> {
    return this.api.patch<void>(`/api/v1/users/${id}/password`, { newPassword });
  }

  listUserSessions(id: string, query: PageQuery = {}): Observable<PageResponse<Session>> {
    return this.api.getPage<Session>(`/api/v1/users/${id}/sessions`, query);
  }

  revokeUserSession(id: string, sessionId: string): Observable<void> {
    return this.api.delete<void>(`/api/v1/users/${id}/sessions/${sessionId}`);
  }

  revokeAllUserSessions(id: string): Observable<void> {
    return this.api.delete<void>(`/api/v1/users/${id}/sessions`);
  }

  resendUserVerification(id: string): Observable<void> {
    return this.api.post<void>(`/api/v1/users/${id}/resend-verification`);
  }

  verifyUserEmail(id: string): Observable<void> {
    return this.api.patch<void>(`/api/v1/users/${id}/verify-email`);
  }

  unverifyUserEmail(id: string): Observable<void> {
    return this.api.patch<void>(`/api/v1/users/${id}/unverify-email`);
  }

  unlinkUserGoogle(id: string): Observable<void> {
    return this.api.delete<void>(`/api/v1/users/${id}/google`);
  }

}
