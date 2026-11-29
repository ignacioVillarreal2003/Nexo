import {ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {Observable} from 'rxjs';
import {AppError} from '@core/models/api.model';
import {Topic, TopicContentSummary, TopicSource} from '@core/models/catalog';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {RelativeTimePipe} from '@shared/pipes/relative-time.pipe';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {CatalogService} from '../data/catalog.service';
import {SubscriptionService} from '../data/subscription.service';
import {TopicBadgeComponent} from '../ui/topic-badge.component';

@Component({
  selector: 'app-topic-detail',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ButtonComponent, EmptyStateComponent, IconComponent, PageHeaderComponent,
    RelativeTimePipe, SkeletonComponent, TopicBadgeComponent, TranslatePipe],
  templateUrl: './topic-detail.component.html',
  styleUrl: './topic-detail.component.scss',
})
export class TopicDetailComponent implements OnInit {
  private readonly catalog = inject(CatalogService);
  private readonly subscriptions = inject(SubscriptionService);
  private readonly toast = inject(ToastService);

  readonly slug = input.required<string>();

  readonly topic = signal<Topic | null>(null);
  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly sources = signal<TopicSource[] | null>(null);
  readonly summary = signal<TopicContentSummary | null>(null);
  readonly busy = signal(false);
  readonly following = computed(() => {
    const topic = this.topic();
    return !!topic && this.subscriptions.followedTopicIds().has(topic.id);
  });

  ngOnInit(): void {
    if (!this.subscriptions.loaded()) {
      this.subscriptions.load().subscribe({error: () => undefined});
    }
    this.catalog.topic(this.slug()).subscribe({
      next: (topic) => {
        this.topic.set(topic);
        this.loading.set(false);
        this.catalog.sources(topic.id).subscribe({next: (s) => this.sources.set(s), error: () => this.sources.set([])});
        this.catalog.contentSummary(topic.id, 6).subscribe({
          next: (s) => this.summary.set(s),
          error: () => this.summary.set({publishedLast7Days: 0, latest: []}),
        });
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

  toggle(): void {
    const topic = this.topic();
    if (!topic) {
      return;
    }
    this.busy.set(true);
    const request: Observable<unknown> = this.following()
      ? this.subscriptions.unsubscribe(topic.id)
      : this.subscriptions.subscribe(topic.id);
    request.subscribe({
      next: () => this.busy.set(false),
      error: (e: AppError) => {
        this.busy.set(false);
        this.toast.error(e.message);
      },
    });
  }
}
