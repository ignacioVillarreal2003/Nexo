import {Injectable, computed, inject, signal} from '@angular/core';
import {Observable, tap} from 'rxjs';
import {DeliverySettings, Subscription} from '@core/models/feed';
import {AuthenticationService} from '@core/services/authentication/authentication.service';
import {SubscriptionApiService} from '@core/services/subscription';

@Injectable({providedIn: 'root'})
export class SubscriptionService {
  private readonly api = inject(SubscriptionApiService);

  private readonly auth = inject(AuthenticationService);

  // The service outlives a session, so what it holds is only shown to the account it was loaded for.
  private readonly store = signal<{owner: string | null; complete: boolean; list: Subscription[]}>(
    {owner: null, complete: false, list: []});
  private readonly owner = computed(() => this.auth.user()?.id ?? null);

  readonly subscriptions = computed(() => (this.store().owner === this.owner() ? this.store().list : []));
  readonly loaded = computed(() => this.store().complete && this.store().owner === this.owner());
  readonly followedTopicIds = computed(() => new Set(this.subscriptions().map((s) => s.topicId)));

  load(): Observable<Subscription[]> {
    const owner = this.owner();
    return this.api.get<Subscription[]>('/api/v1/subscriptions').pipe(
      tap((list) => this.store.set({owner, complete: true, list})),
    );
  }

  subscribe(topicId: string): Observable<Subscription> {
    return this.api.post<Subscription>('/api/v1/subscriptions', {topicId}).pipe(
      tap((created) => this.change((list) => [...list.filter((s) => s.topicId !== topicId), created])),
    );
  }

  unsubscribe(topicId: string): Observable<void> {
    return this.api.delete<void>(`/api/v1/subscriptions/${topicId}`).pipe(
      tap(() => this.change((list) => list.filter((s) => s.topicId !== topicId))),
    );
  }

  private change(update: (list: Subscription[]) => Subscription[]): void {
    this.store.set({owner: this.owner(), complete: this.loaded(), list: update(this.subscriptions())});
  }

  settings(): Observable<DeliverySettings> {
    return this.api.get<DeliverySettings>('/api/v1/delivery-settings');
  }

  updateSettings(settings: DeliverySettings): Observable<DeliverySettings> {
    return this.api.put<DeliverySettings>('/api/v1/delivery-settings', settings);
  }
}
