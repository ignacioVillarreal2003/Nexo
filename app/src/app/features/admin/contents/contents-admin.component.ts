import {ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal} from '@angular/core';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {RouterLink} from '@angular/router';
import {EMPTY, Subject, catchError, debounceTime, switchMap} from 'rxjs';
import {AppError} from '@core/models/api.model';
import {TopicDetail} from '@core/models/catalog';
import {ContentItem, ContentSort, ContentStatus} from '@core/models/pipeline';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {RelativeTimePipe} from '@shared/pipes/relative-time.pipe';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {DialogService} from '@shared/ui/dialog/dialog.service';
import {FilterToggleComponent} from '@shared/ui/filter-toggle/filter-toggle.component';
import {
  FiltersDialogComponent,
  FiltersDialogData,
  FiltersDialogResult,
} from '@shared/ui/filters-dialog/filters-dialog.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {PaginationComponent} from '@shared/ui/pagination/pagination.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {pageFromUrl, pageToUrl, syncUrlState} from '@shared/utils/url-state';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const STATUSES: ContentStatus[] = ['PUBLISHED', 'DUPLICATE', 'REJECTED', 'HIDDEN'];
const SORTS: ContentSort[] = ['NEWEST', 'OLDEST', 'QUALITY'];

@Component({
  selector: 'app-contents-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RelativeTimePipe, PageHeaderComponent, BadgeComponent, FilterToggleComponent, IconComponent,
    PaginationComponent, SkeletonComponent, TranslatePipe],
  templateUrl: './contents-admin.component.html',
  styleUrls: ['../nexo-ui/admin-list.scss', './contents-admin.component.scss'],
})
export class ContentsAdminComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(DialogService);
  private readonly i18n = inject(TranslationService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fetch$ = new Subject<void>();

  readonly rows = signal<ContentItem[]>([]);
  readonly topics = signal<TopicDetail[]>([]);
  readonly loading = signal(true);
  readonly filtersOpen = signal(false);
  readonly status = signal<ContentStatus | ''>('');
  readonly topicId = signal('');
  readonly sort = signal<ContentSort>('NEWEST');
  readonly search = signal('');
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly first = signal(true);
  readonly last = signal(true);
  readonly tone = statusTone;

  private readonly urlState = (() => {
    const params = syncUrlState(() => ({
      q: this.search().trim(), status: this.status(), topic: this.topicId(),
      sort: this.sort() === 'NEWEST' ? '' : this.sort(), page: pageToUrl(this.page()),
    }));
    this.search.set(params.get('q') ?? '');
    this.status.set((params.get('status') ?? '') as ContentStatus | '');
    this.topicId.set(params.get('topic') ?? '');
    this.sort.set((SORTS.includes(params.get('sort') as ContentSort) ? params.get('sort') : 'NEWEST') as ContentSort);
    this.page.set(pageFromUrl(params));
    return params;
  })();

  private readonly topicNames = computed(() => new Map(this.topics().map((t) => [t.topic.id, t.topic.name])));
  private readonly search$ = new Subject<string>();

  ngOnInit(): void {
    this.admin.topicDetails().subscribe({next: (t) => this.topics.set(t), error: () => undefined});
    this.search$.pipe(debounceTime(300)).subscribe((value) => {
      this.search.set(value);
      this.goTo(0);
    });
    // switchMap drops the answer of an earlier filter that arrives after a newer one.
    this.fetch$
      .pipe(
        switchMap(() =>
          this.admin
            .searchContents({
              status: this.status(), topicId: this.topicId() || undefined, search: this.search() || undefined,
              sort: this.sort(), page: this.page(),
            })
            .pipe(
              catchError((e: AppError) => {
                this.loading.set(false);
                this.toast.error(e.message);
                return EMPTY;
              }),
            ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((page) => {
        this.rows.set(page.content);
        this.totalPages.set(page.totalPages);
        this.first.set(page.first);
        this.last.set(page.last);
        this.loading.set(false);
      });
    this.fetch();
  }

  onSearch(value: string): void {
    this.search$.next(value);
  }

  openFilters(): void {
    this.filtersOpen.set(true);
    const t = (key: string) => this.i18n.translate(key);
    const ref = this.dialog.open<FiltersDialogComponent, FiltersDialogData, FiltersDialogResult | undefined>(
      FiltersDialogComponent,
      {
        data: {
          title: t('admin.contents.filters'),
          fields: [
            {
              key: 'sort', type: 'select', label: t('admin.contents.sort'),
              options: SORTS.map((s) => ({value: s, label: t(`admin.contents.sortValue.${s}`)})),
            },
            {
              key: 'status', type: 'select', label: t('admin.contents.status'),
              options: [{value: '', label: t('admin.contents.allStatuses')},
                ...STATUSES.map((s) => ({value: s, label: t(`admin.contents.statusValue.${s}`)}))],
            },
            {
              key: 'topic', type: 'select', label: t('admin.contents.topic'),
              options: [{value: '', label: t('admin.contents.allTopics')},
                ...this.topics().map((d) => ({value: d.topic.id, label: d.topic.name}))],
            },
          ],
          values: {sort: this.sort(), status: this.status(), topic: this.topicId()},
        },
      },
    );
    ref.closed.subscribe((result) => {
      this.filtersOpen.set(false);
      if (!result) {
        return;
      }
      this.sort.set((result['sort'] || 'NEWEST') as ContentSort);
      this.status.set((result['status'] ?? '') as ContentStatus | '');
      this.topicId.set(result['topic'] ?? '');
      this.goTo(0);
    });
  }

  goTo(page: number): void {
    this.page.set(page);
    this.fetch();
  }

  topicNamesOf(item: ContentItem): string {
    return item.topicIds.map((id) => this.topicNames().get(id) ?? '—').join(', ');
  }

  private fetch(): void {
    this.loading.set(true);
    this.fetch$.next();
  }
}
