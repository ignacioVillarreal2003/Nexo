import {ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal} from '@angular/core';
import {DatePipe, Location} from '@angular/common';
import {Router, RouterLink} from '@angular/router';
import {AppError} from '@core/models/api.model';
import {FeedItem} from '@core/models/feed';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {FeedService} from '../data/feed.service';

@Component({
  selector: 'app-news-detail',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, ButtonComponent, EmptyStateComponent, IconComponent, SkeletonComponent, TranslatePipe],
  templateUrl: './news-detail.component.html',
  styleUrl: './news-detail.component.scss',
})
export class NewsDetailComponent implements OnInit {
  private readonly feed = inject(FeedService);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);
  private readonly location = inject(Location);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  readonly item = signal<FeedItem | null>(null);
  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly imageFailed = signal(false);
  readonly toggling = signal(false);

  private readonly english = computed(() => this.i18n.locale().startsWith('en'));
  readonly title = computed(() => {
    const it = this.item();
    return it ? (this.english() && it.titleEn) || it.title : '';
  });
  readonly summary = computed(() => {
    const it = this.item();
    return it ? (this.english() && it.summaryEn) || it.summary : '';
  });
  readonly blocks = computed<{heading: boolean; text: string}[]>(() => {
    const it = this.item();
    const text = it ? (this.english() && it.detailedSummaryEn) || it.detailedSummary || '' : '';
    return text
      .split(/\n\s*\n/)
      .map((p) => p.trim())
      .filter(Boolean)
      .map((p) => (p.startsWith('## ') ? {heading: true, text: p.slice(3).trim()} : {heading: false, text: p}));
  });
  readonly keyPoints = computed(() => {
    const it = this.item();
    if (!it) {
      return [];
    }
    const english = it.keyPointsEn ?? [];
    return (this.english() && english.length ? english : it.keyPoints) ?? [];
  });
  readonly whyItMatters = computed(() => {
    const it = this.item();
    return it ? (this.english() && it.whyItMattersEn) || it.whyItMatters || '' : '';
  });
  readonly source = computed(() => {
    const it = this.item();
    if (!it) {
      return '';
    }
    if (it.sourceName) {
      return it.sourceName.split(' · vía ')[0].trim();
    }
    try {
      return new URL(it.originalUrl).hostname.replace(/^www\./, '');
    } catch {
      return '';
    }
  });

  ngOnInit(): void {
    this.feed.item(this.id()).subscribe({
      next: (item) => {
        this.item.set(item);
        this.loading.set(false);
        if (!item.readAt) {
          this.item.set({...item, readAt: new Date().toISOString()});
          this.feed.markRead(item.id, true).subscribe({error: () => undefined});
        }
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.notFound.set(true);
        if (e.status !== 404) {
          this.toast.error(e.message);
        }
      },
    });
  }

  onImageLoad(event: Event): void {
    if ((event.target as HTMLImageElement).naturalWidth < 120) {
      this.imageFailed.set(true);
    }
  }

  back(): void {
    const state = this.location.getState() as {navigationId?: number} | null;
    if (state?.navigationId && state.navigationId > 1) {
      this.location.back();
    } else {
      this.router.navigateByUrl('/my-day');
    }
  }

  toggleRead(): void {
    const it = this.item();
    if (!it) {
      return;
    }
    const read = !it.readAt;
    this.toggling.set(true);
    this.feed.markRead(it.id, read).subscribe({
      next: () => {
        this.item.set({...it, readAt: read ? new Date().toISOString() : null});
        this.toggling.set(false);
      },
      error: (e: AppError) => {
        this.toggling.set(false);
        this.toast.error(e.message);
      },
    });
  }
}
