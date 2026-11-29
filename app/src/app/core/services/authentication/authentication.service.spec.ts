import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { environment } from '@env/environment';
import { AuthenticationService } from './authentication.service';
import { TokenStorageService } from './token-storage.service';

const REFRESH_URL = `${environment.authenticationApiUrl}/api/v1/authentication/refresh`;
const SESSION = { accessToken: 'access', refreshToken: 'refresh', expiresAt: Date.now() + 3_600_000 };

describe('AuthenticationService token refresh', () => {
  let auth: AuthenticationService;
  let storage: TokenStorageService;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    storage = TestBed.inject(TokenStorageService);
    storage.set(SESSION);
    auth = TestBed.inject(AuthenticationService);
    controller = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    storage.clear();
    controller.verify();
  });

  function refreshAndFail(status: number): void {
    let failed: unknown;
    auth.refreshAccessToken().subscribe({ error: (e: HttpErrorResponse) => (failed = e) });
    controller.expectOne(REFRESH_URL).flush({}, { status, statusText: 'error' });
    expect(failed).toBeDefined();
  }

  it('keeps the session when the server is unavailable', () => {
    refreshAndFail(503);

    expect(storage.refreshToken).toBe('refresh');
  });

  it('does not revive a session that was closed while the refresh was in flight', () => {
    auth.refreshAccessToken().subscribe({ error: () => undefined });
    const request = controller.expectOne(REFRESH_URL);
    storage.clear();
    request.flush({ data: { accessToken: 'new', refreshToken: 'new', expiresIn: 900, user: {} } });

    expect(storage.get()).toBeNull();
  });

  it('ends the session when the refresh token is rejected', () => {
    refreshAndFail(401);

    expect(storage.get()).toBeNull();
  });
});
