import {ChangeDetectionStrategy, Component, OnInit, inject, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {AppError} from '@core/models/api.model';
import {Source} from '@core/models/catalog';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {PaginationComponent} from '@shared/ui/pagination/pagination.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {clientPagination} from '@shared/utils/client-pagination';
import {pageFromUrl, pageToUrl, syncUrlState} from '@shared/utils/url-state';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

@Component({
  selector: 'app-sources-admin',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, PageHeaderComponent, ButtonComponent, BadgeComponent, SkeletonComponent, PaginationComponent,
    TranslatePipe],
  templateUrl: './sources-admin.component.html',
  styleUrl: '../nexo-ui/admin-list.scss',
})
export class SourcesAdminComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly toast = inject(ToastService);

  readonly sources = signal<Source[]>([]);
  readonly pager = clientPagination(this.sources);
  readonly loading = signal(true);
  readonly tone = statusTone;

  private readonly urlState = (() => {
    const params = syncUrlState(() => ({page: pageToUrl(this.pager.page())}));
    this.pager.goTo(pageFromUrl(params));
    return params;
  })();

  ngOnInit(): void {
    this.admin.sources().subscribe({
      next: (sources) => {
        this.sources.set(sources);
        this.loading.set(false);
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.toast.error(e.message);
      },
    });
  }
}
