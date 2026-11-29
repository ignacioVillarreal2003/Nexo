import {Injectable, inject} from '@angular/core';
import {Observable} from 'rxjs';
import {Category, Topic, TopicContentSummary, TopicSource} from '@core/models/catalog';
import {ContentApiService} from '@core/services/content';
import {TopicApiService} from '@core/services/topic';

@Injectable({providedIn: 'root'})
export class CatalogService {
  private readonly api = inject(TopicApiService);
  private readonly content = inject(ContentApiService);

  categories(): Observable<Category[]> {
    return this.api.get<Category[]>('/api/v1/categories');
  }

  topic(idOrSlug: string): Observable<Topic> {
    return this.api.get<Topic>(`/api/v1/topics/${idOrSlug}`);
  }

  sources(topicId: string): Observable<TopicSource[]> {
    return this.api.get<TopicSource[]>(`/api/v1/topics/${topicId}/sources`);
  }

  contentSummary(topicId: string, limit = 3): Observable<TopicContentSummary> {
    return this.content.get<TopicContentSummary>(`/api/v1/topics/${topicId}/content-summary`, {limit});
  }
}
