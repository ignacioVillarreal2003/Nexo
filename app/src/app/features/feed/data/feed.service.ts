import {Injectable, inject} from '@angular/core';
import {Observable, map} from 'rxjs';
import {PageResponse} from '@core/models/api.model';
import {DayView, FeedItem, HistoryQuery} from '@core/models/feed';
import {DeliveryApiService} from '@core/services/delivery';

@Injectable({providedIn: 'root'})
export class FeedService {
  private readonly api = inject(DeliveryApiService);

  day(date?: string, topicId?: string): Observable<DayView> {
    return this.api.get<DayView>('/api/v1/feed', {date, topicId});
  }

  item(id: string): Observable<FeedItem> {
    return this.api.get<FeedItem>(`/api/v1/feed/${id}`);
  }

  history(query: HistoryQuery): Observable<PageResponse<FeedItem>> {
    return this.api.getPage<FeedItem>('/api/v1/feed/history', {...query});
  }

  search(term: string): Observable<FeedItem[]> {
    return this.history({search: term, size: 6}).pipe(map((page) => page.content));
  }

  refresh(): Observable<{delivered: number; collecting: boolean}> {
    return this.api.post<{delivered: number; collecting: boolean}>('/api/v1/feed/refresh');
  }

  emailMe(): Observable<{emailed: number; collecting: boolean}> {
    return this.api.post<{emailed: number; collecting: boolean}>('/api/v1/feed/email');
  }

  markRead(id: string, read: boolean): Observable<void> {
    return read ? this.api.post<void>(`/api/v1/feed/${id}/read`) : this.api.delete<void>(`/api/v1/feed/${id}/read`);
  }
}
