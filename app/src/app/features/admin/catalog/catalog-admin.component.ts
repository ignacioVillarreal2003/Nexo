import {ChangeDetectionStrategy, Component, OnInit, computed, inject, signal} from '@angular/core';
import {RouterLink, Router} from '@angular/router';
import {forkJoin} from 'rxjs';
import {AppError} from '@core/models/api.model';
import {Category, TopicDetail} from '@core/models/catalog';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {TopicBadgeComponent} from '@features/feed/ui/topic-badge.component';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

@Component({
  selector: 'app-catalog-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, PageHeaderComponent, ButtonComponent, BadgeComponent, EmptyStateComponent, IconComponent, SkeletonComponent, TopicBadgeComponent,
    TranslatePipe],
  templateUrl: './catalog-admin.component.html',
  styleUrls: ['../nexo-ui/admin-list.scss', './catalog-admin.component.scss'],
})
export class CatalogAdminComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);

  readonly categories = signal<Category[]>([]);
  readonly topics = signal<TopicDetail[]>([]);
  readonly loading = signal(true);
  private readonly expanded = signal<ReadonlySet<string>>(new Set());
  readonly tone = statusTone;

  private readonly byCategory = computed(() => {
    const map = new Map<string, TopicDetail[]>();
    for (const detail of this.topics()) {
      map.set(detail.topic.categoryId, [...(map.get(detail.topic.categoryId) ?? []), detail]);
    }
    return map;
  });

  ngOnInit(): void {
    this.load();
  }

  isExpanded(categoryId: string): boolean {
    return this.expanded().has(categoryId);
  }

  toggleExpanded(categoryId: string): void {
    this.expanded.update((ids) => {
      const next = new Set(ids);
      if (!next.delete(categoryId)) {
        next.add(categoryId);
      }
      return next;
    });
  }

  topicsOf(categoryId: string): TopicDetail[] {
    return this.byCategory().get(categoryId) ?? [];
  }

  editTopic(detail: TopicDetail): void {
    this.router.navigate(['/admin/catalog/topics', detail.topic.id]);
  }

  private load(): void {
    forkJoin({
      categories: this.admin.categories(),
      topics: this.admin.topicDetails(),
    }).subscribe({
      next: ({categories, topics}) => {
        this.categories.set(categories);
        this.topics.set(topics);
        this.loading.set(false);
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.toast.error(e.message);
      },
    });
  }
}
