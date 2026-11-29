import {ChangeDetectionStrategy, Component, computed, inject, input, output, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {FeedItem} from '@core/models/feed';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {IconComponent} from '@shared/ui/icon/icon.component';

const MIN_IMAGE_WIDTH = 120;

@Component({
  selector: 'app-feed-item-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, TranslatePipe],
  templateUrl: './feed-item-card.component.html',
  styleUrl: './feed-item-card.component.scss',
})
export class FeedItemCardComponent {
  private readonly i18n = inject(TranslationService);

  readonly item = input.required<FeedItem>();

  readonly toggleRead = output<FeedItem>();

  readonly imageFailed = signal(false);
  readonly imageLoaded = signal(false);

  private readonly english = computed(() => this.i18n.locale().startsWith('en'));
  readonly title = computed(() => (this.english() && this.item().titleEn) || this.item().title);
  readonly summary = computed(() => (this.english() && this.item().summaryEn) || this.item().summary);

  onImageLoad(event: Event): void {
    const image = event.target as HTMLImageElement;
    if (image.naturalWidth < MIN_IMAGE_WIDTH) {
      this.imageFailed.set(true);
      return;
    }
    this.imageLoaded.set(true);
  }
}
