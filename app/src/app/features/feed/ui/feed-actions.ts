import {Injectable, WritableSignal, inject} from '@angular/core';
import {AppError} from '@core/models/api.model';
import {FeedItem} from '@core/models/feed';
import {TranslationService} from '@core/services/i18n';
import {ToastService} from '@core/services/toast.service';
import {FeedService} from '../data/feed.service';

@Injectable({providedIn: 'root'})
export class FeedActions {
  private readonly feed = inject(FeedService);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  toggleRead(items: WritableSignal<FeedItem[]>, item: FeedItem): void {
    const read = !item.readAt;
    this.patch(items, item.id, {readAt: read ? new Date().toISOString() : null});
    this.feed.markRead(item.id, read).subscribe({
      error: (e: AppError) => {
        this.patch(items, item.id, {readAt: item.readAt});
        this.toast.error(e.message);
      },
    });
  }

  private patch(items: WritableSignal<FeedItem[]>, id: string, changes: Partial<FeedItem>): void {
    items.update((list) => list.map((i) => (i.id === id ? {...i, ...changes} : i)));
  }
}
