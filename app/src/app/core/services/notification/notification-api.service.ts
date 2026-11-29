import {Injectable} from '@angular/core';
import {environment} from '@env/environment';
import {BaseApiService} from '@core/services/http/base-api.service';

@Injectable({providedIn: 'root'})
export class NotificationApiService extends BaseApiService {
  protected readonly base = environment.notificationApiUrl;
}
