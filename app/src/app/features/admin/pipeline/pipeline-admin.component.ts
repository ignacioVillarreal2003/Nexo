import {ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal} from '@angular/core';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {DatePipe, DecimalPipe} from '@angular/common';
import {EMPTY, Subscription, catchError, forkJoin, interval, of, switchMap, takeWhile} from 'rxjs';
import {AppError} from '@core/models/api.model';
import {
  CollectionState,
  ContentStatistics,
  DeliveryRun,
  DeliveryStatistics,
  PipelineError,
  PipelineRun,
  SubscriptionStatistics,
} from '@core/models/pipeline';
import {AuthenticationService} from '@core/services/authentication/authentication.service';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {RelativeTimePipe} from '@shared/pipes/relative-time.pipe';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {IconName} from '@shared/ui/icon/icons';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const PROCESSING_WINDOW_MS = 24 * 60 * 60 * 1000;
const PROCESSING_POLL_MS = 5000;
const CHART_RUNS = 12;
const DONUT_RADIUS = 52;
const DONUT_CIRCUMFERENCE = 2 * Math.PI * DONUT_RADIUS;
const DONUT_GAP = 3;

export type Outcome = 'published' | 'duplicate' | 'rejected' | 'failed' | 'pending';

export const OUTCOMES: readonly Outcome[] = ['published', 'duplicate', 'rejected', 'failed', 'pending'];

const CONTENT_STATUSES = ['PUBLISHED', 'DUPLICATE', 'REJECTED', 'HIDDEN'] as const;
const STATUS_SLOT: Record<string, Outcome> = {
  PUBLISHED: 'published', DUPLICATE: 'duplicate', REJECTED: 'rejected', HIDDEN: 'failed',
};

interface Kpi {
  icon: IconName;
  value: string;
  label: string;
  detail: string;
}

interface Segment {
  outcome: Outcome;
  value: number;
}

interface RunBar {
  run: PipelineRun;
  segments: Segment[];
  total: number;
}

interface DonutArc {
  status: string;
  slot: Outcome;
  value: number;
  percent: number;
  dash: string;
  offset: number;
}

@Component({
  selector: 'app-pipeline-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, RelativeTimePipe, PageHeaderComponent, ButtonComponent, BadgeComponent,
    IconComponent, TranslatePipe],
  templateUrl: './pipeline-admin.component.html',
  styleUrls: ['../nexo-ui/admin-list.scss', './pipeline-admin.component.scss'],
})
export class PipelineAdminComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly auth = inject(AuthenticationService);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);
  private readonly destroyRef = inject(DestroyRef);

  readonly subscriptionStats = signal<SubscriptionStatistics | null>(null);
  readonly contentStats = signal<ContentStatistics | null>(null);
  readonly deliveryStats = signal<DeliveryStatistics | null>(null);
  readonly runs = signal<PipelineRun[]>([]);
  readonly errors = signal<PipelineError[]>([]);
  readonly deliveryRuns = signal<DeliveryRun[]>([]);
  readonly collection = signal<CollectionState | null>(null);
  readonly selectedRun = signal<string | null>(null);
  readonly delivering = signal(false);
  readonly hovered = signal<RunBar | null>(null);
  readonly tipLeft = signal(0);
  readonly tone = statusTone;
  readonly outcomes = OUTCOMES;
  readonly donutCircumference = DONUT_CIRCUMFERENCE;
  readonly donutRadius = DONUT_RADIUS;

  readonly canManagePipeline = this.auth.permissions().has('PIPELINE_MANAGE');
  readonly canDeliver = this.auth.permissions().has('DELIVERY_MANAGE');
  readonly canReadStatistics = this.auth.permissions().has('STATISTICS_READ');

  readonly processingRuns = computed(() => this.runs().filter((r) => this.pending(r) > 0
    && Date.now() - new Date(r.startedAt).getTime() < PROCESSING_WINDOW_MS));
  private processingPoll: Subscription | null = null;

  readonly readRate = computed(() => {
    const stats = this.deliveryStats();
    return stats && stats.deliveriesLast7Days ? Math.round((100 * stats.readLast7Days) / stats.deliveriesLast7Days) : 0;
  });

  readonly kpis = computed<Kpi[]>(() => {
    const subs = this.subscriptionStats();
    const contents = this.contentStats();
    const deliveries = this.deliveryStats();
    const t = (key: string, params?: Record<string, string | number>) => this.i18n.translate(key, params);
    const num = (value: number | undefined) => (value === undefined ? '–' : value.toLocaleString());
    return [
      {icon: 'users', value: num(subs?.subscribedUsers), label: t('admin.pipeline.kpi.readers'),
        detail: t('admin.pipeline.kpi.readersDetail', {count: subs?.activeSubscriptions ?? 0})},
      {icon: 'newspaper', value: num(contents?.publishedLast24Hours), label: t('admin.pipeline.kpi.published'),
        detail: t('admin.pipeline.kpi.publishedDetail', {count: contents?.publishedLast7Days ?? 0})},
      {icon: 'mail-send', value: num(deliveries?.deliveriesLast24Hours), label: t('admin.pipeline.kpi.delivered'),
        detail: t('admin.pipeline.kpi.deliveredDetail', {count: deliveries?.deliveriesLast7Days ?? 0})},
      {icon: 'filter-x', value: num(contents ? this.statusCount('DUPLICATE') + this.statusCount('REJECTED') : undefined),
        label: t('admin.pipeline.kpi.discarded'),
        detail: t('admin.pipeline.kpi.discardedDetail', {
          duplicates: this.statusCount('DUPLICATE'), rejected: this.statusCount('REJECTED'),
        })},
    ];
  });

  readonly runBars = computed<RunBar[]>(() => this.runs().slice(0, CHART_RUNS).reverse().map((run) => {
    const segments: Segment[] = [
      {outcome: 'published', value: run.itemsPublished},
      {outcome: 'duplicate', value: run.itemsDuplicate},
      {outcome: 'rejected', value: run.itemsRejected},
      {outcome: 'failed', value: run.itemsFailed},
      {outcome: 'pending', value: this.pending(run)},
    ];
    return {run, segments: segments.filter((s) => s.value > 0), total: Math.max(run.itemsCollected, 0)};
  }));

  readonly chartMax = computed(() => Math.max(1, ...this.runBars().map((b) => b.total)));

  readonly chartTotals = computed(() => {
    const totals: Record<Outcome, number> = {published: 0, duplicate: 0, rejected: 0, failed: 0, pending: 0};
    for (const bar of this.runBars()) {
      for (const s of bar.segments) {
        totals[s.outcome] += s.value;
      }
    }
    return totals;
  });

  readonly donutTotal = computed(() => CONTENT_STATUSES.reduce((sum, s) => sum + this.statusCount(s), 0));

  readonly donutArcs = computed<DonutArc[]>(() => {
    const total = this.donutTotal();
    if (!total) {
      return [];
    }
    let cursor = 0;
    return CONTENT_STATUSES.filter((s) => this.statusCount(s) > 0).map((status) => {
      const value = this.statusCount(status);
      const length = (value / total) * DONUT_CIRCUMFERENCE;
      const visible = Math.max(length - DONUT_GAP, 1);
      const arc = {
        status, slot: STATUS_SLOT[status], value, percent: Math.round((100 * value) / total),
        dash: `${visible} ${DONUT_CIRCUMFERENCE - visible}`, offset: -cursor,
      };
      cursor += length;
      return arc;
    });
  });

  readonly topTopics = computed(() => {
    const topics = this.subscriptionStats()?.topTopics ?? [];
    const max = Math.max(1, ...topics.map((t) => t.subscribers));
    return topics.slice(0, 8).map((t) => ({...t, width: Math.max(4, (100 * t.subscribers) / max)}));
  });

  readonly collectionProgress = computed(() => {
    const state = this.collection();
    return state && state.topicsPlanned ? Math.round((100 * state.topicsDone) / state.topicsPlanned) : 0;
  });

  ngOnInit(): void {
    this.load();
    this.admin.collection().subscribe({next: (state) => this.collection.set(state), error: () => undefined});
  }

  pending(run: PipelineRun): number {
    return Math.max(0, run.itemsCollected - run.itemsProcessed);
  }

  progress(run: PipelineRun): number {
    return run.itemsCollected ? Math.round((100 * run.itemsProcessed) / run.itemsCollected) : 100;
  }

  statusCount(status: string): number {
    return this.contentStats()?.byStatus[status] ?? 0;
  }

  hover(bar: RunBar, index: number): void {
    this.hovered.set(bar);
    this.tipLeft.set(((index + 0.5) / this.runBars().length) * 100);
  }

  barHeight(bar: RunBar): number {
    return Math.max(2, (100 * bar.total) / this.chartMax());
  }

  segmentShare(segment: Segment, bar: RunBar): number {
    return bar.total ? (100 * segment.value) / bar.total : 0;
  }

  outcomeShare(run: PipelineRun, outcome: Outcome): number {
    const value = {
      published: run.itemsPublished, duplicate: run.itemsDuplicate, rejected: run.itemsRejected,
      failed: run.itemsFailed, pending: this.pending(run),
    }[outcome];
    return run.itemsCollected ? (100 * value) / run.itemsCollected : 0;
  }

  collect(): void {
    this.admin.collect().subscribe({
      next: () => {
        this.toast.info(this.i18n.translate('admin.pipeline.collectStarted'));
        interval(3000)
          .pipe(
            switchMap(() => this.admin.collection().pipe(catchError(() => EMPTY))),
            takeWhile((state) => state.running, true),
            takeUntilDestroyed(this.destroyRef),
          )
          .subscribe((state) => {
            this.collection.set(state);
            if (!state.running) {
              this.toast.success(this.i18n.translate('admin.pipeline.collectFinished', {count: state.itemsPublished}));
              this.load();
            }
          });
      },
      error: (e: AppError) => this.toast.error(e.message),
    });
  }

  deliver(): void {
    this.delivering.set(true);
    this.admin.deliver().subscribe({
      next: (result) => {
        this.delivering.set(false);
        this.toast.success(this.i18n.translate('admin.pipeline.deliveryDone', {
          deliveries: result.deliveries, users: result.users,
        }));
        this.load();
      },
      error: (e: AppError) => {
        this.delivering.set(false);
        this.toast.error(e.message);
      },
    });
  }

  showErrors(runId: string | null): void {
    this.selectedRun.set(runId);
    this.admin.errors(runId ?? undefined).subscribe({next: (page) => this.errors.set(page.content), error: () => undefined});
  }

  duration(start: string, end: string | null): string {
    if (!end) {
      return this.i18n.translate('admin.pipeline.inProgress');
    }
    const seconds = Math.round((new Date(end).getTime() - new Date(start).getTime()) / 1000);
    return seconds < 60 ? `${seconds} s` : `${Math.floor(seconds / 60)} min ${seconds % 60} s`;
  }

  private load(): void {
    const empty = <T>() => of(null as T | null);
    forkJoin({
      subscriptions: this.canReadStatistics ? this.admin.subscriptionStatistics().pipe(catchError(empty)) : empty(),
      contents: this.canReadStatistics ? this.admin.contentStatistics().pipe(catchError(empty)) : empty(),
      deliveries: this.canReadStatistics ? this.admin.deliveryStatistics().pipe(catchError(empty)) : empty(),
      runs: this.admin.runs().pipe(catchError(empty)),
      deliveryRuns: this.canDeliver ? this.admin.deliveryRuns().pipe(catchError(empty)) : empty(),
    }).subscribe((result) => {
      this.subscriptionStats.set(result.subscriptions as SubscriptionStatistics | null);
      this.contentStats.set(result.contents as ContentStatistics | null);
      this.deliveryStats.set(result.deliveries as DeliveryStatistics | null);
      this.runs.set((result.runs as {content: PipelineRun[]} | null)?.content ?? []);
      this.deliveryRuns.set((result.deliveryRuns as {content: DeliveryRun[]} | null)?.content ?? []);
      this.watchProcessing();
    });
    this.showErrors(this.selectedRun());
  }

  private watchProcessing(): void {
    if (this.processingRuns().length === 0 || this.processingPoll) {
      return;
    }
    this.processingPoll = interval(PROCESSING_POLL_MS)
      .pipe(switchMap(() => this.admin.runs().pipe(catchError(() => of(null)))), takeUntilDestroyed(this.destroyRef))
      .subscribe((page) => {
        if (page) {
          this.runs.set(page.content);
        }
        if (this.processingRuns().length === 0) {
          this.processingPoll?.unsubscribe();
          this.processingPoll = null;
          this.load();
        }
      });
  }
}
