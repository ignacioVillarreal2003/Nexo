import {ChangeDetectionStrategy, Component, OnInit, computed, inject, signal} from '@angular/core';
import {RouterLink} from '@angular/router';
import {EMPTY, Subject, catchError, debounceTime, distinctUntilChanged, switchMap} from 'rxjs';
import {AuthenticationService} from '@core/services/authentication/authentication.service';
import {User} from '@core/models/authentication';
import {Role, UserListQuery} from '@core/models/admin';
import {AppError} from '@core/models/api.model';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {AdminApiService} from '@core/services/admin/admin-api.service';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {CardComponent} from '@shared/ui/card/card.component';
import {AvatarComponent} from '@shared/ui/avatar/avatar.component';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {PaginationComponent} from '@shared/ui/pagination/pagination.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {FilterToggleComponent} from '@shared/ui/filter-toggle/filter-toggle.component';
import {DialogService} from '@shared/ui/dialog/dialog.service';
import {pageFromUrl, pageToUrl, syncUrlState} from '@shared/utils/url-state';
import {
  FiltersDialogComponent,
  FiltersDialogData,
  FiltersDialogResult,
} from '@shared/ui/filters-dialog/filters-dialog.component';

@Component({
  selector: 'app-users-list',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    PageHeaderComponent,
    ButtonComponent,
    CardComponent,
    AvatarComponent,
    BadgeComponent,
    SkeletonComponent,
    EmptyStateComponent,
    PaginationComponent,
    IconComponent,
    FilterToggleComponent,
    TranslatePipe,
  ],
  templateUrl: './users-list.component.html',
  styleUrl: './users-list.component.scss',
})
export class UsersListComponent implements OnInit {
  private readonly api = inject(AdminApiService);
  private readonly auth = inject(AuthenticationService);
  private readonly i18n = inject(TranslationService);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(DialogService);

  readonly users = signal<User[]>([]);
  readonly loading = signal(true);
  readonly page = signal(0);
  readonly totalPages = signal(0);
  readonly first = signal(true);
  readonly last = signal(true);
  readonly availableRoles = signal<Role[]>([]);
  readonly filtersOpen = signal(false);

  readonly search = signal('');
  readonly active = signal('');
  readonly verified = signal('');
  readonly role = signal('');

  readonly canCreate = computed(() => this.auth.permissions().has('USER_CREATE'));

  private readonly urlState = (() => {
    const params = syncUrlState(() => ({
      q: this.search().trim(), active: this.active(), verified: this.verified(), role: this.role(),
      page: pageToUrl(this.page()),
    }));
    this.search.set(params.get('q') ?? '');
    this.active.set(params.get('active') ?? '');
    this.verified.set(params.get('verified') ?? '');
    this.role.set(params.get('role') ?? '');
    this.page.set(pageFromUrl(params));
    return params;
  })();

  private readonly searchInput$ = new Subject<string>();
  private readonly refresh$ = new Subject<void>();

  ngOnInit(): void {
    this.api.listRoles().subscribe({
      next: (roles) => this.availableRoles.set(roles),
      error: (err: AppError) => this.toast.error(err.message),
    });

    this.searchInput$.pipe(debounceTime(300), distinctUntilChanged()).subscribe((value) => {
      this.search.set(value);
      this.page.set(0);
      this.refresh$.next();
    });

    this.refresh$
      .pipe(
        switchMap(() => {
          this.loading.set(true);
          // Caught here: an error reaching refresh$ would end it, and no filter or page would load again.
          return this.api.listUsers(this.buildQuery()).pipe(
            catchError((err: AppError) => {
              this.loading.set(false);
              this.toast.error(err.message);
              return EMPTY;
            }),
          );
        }),
      )
      .subscribe((result) => {
        this.users.set(result.content);
        this.totalPages.set(result.totalPages);
        this.first.set(result.first);
        this.last.set(result.last);
        this.loading.set(false);
      });

    this.refresh$.next();
  }

  onSearchInput(value: string): void {
    this.searchInput$.next(value);
  }

  onPageChange(page: number): void {
    this.page.set(page);
    this.refresh$.next();
  }

  openFilters(): void {
    this.filtersOpen.set(true);
    const t = (key: string) => this.i18n.translate(key);
    const ref = this.dialog.open<FiltersDialogComponent, FiltersDialogData, FiltersDialogResult | undefined>(
      FiltersDialogComponent,
      {
        data: {
          title: t('admin.users.filters'),
          fields: [
            {
              key: 'active', type: 'select', label: t('admin.users.filter.status'),
              options: [{value: '', label: t('admin.users.filter.allStatuses')},
                {value: 'true', label: t('admin.users.filter.active')},
                {value: 'false', label: t('admin.users.filter.inactive')}],
            },
            {
              key: 'verified', type: 'select', label: t('admin.users.filter.verification'),
              options: [{value: '', label: t('admin.users.filter.allVerification')},
                {value: 'true', label: t('admin.users.emailVerified')},
                {value: 'false', label: t('admin.users.emailUnverified')}],
            },
            {
              key: 'role', type: 'select', label: t('admin.users.filter.role'),
              options: [{value: '', label: t('admin.users.filter.allRoles')},
                ...this.availableRoles().map((r) => ({value: r.name, label: r.name}))],
            },
          ],
          values: {active: this.active(), verified: this.verified(), role: this.role()},
        },
      },
    );
    ref.closed.subscribe((result) => {
      this.filtersOpen.set(false);
      if (!result) {
        return;
      }
      this.active.set(result['active'] ?? '');
      this.verified.set(result['verified'] ?? '');
      this.role.set(result['role'] ?? '');
      this.page.set(0);
      this.refresh$.next();
    });
  }



  private buildQuery(): UserListQuery {
    return {
      page: this.page(),
      size: 20,
      sort: 'createdAt,desc',
      search: this.search() || undefined,
      active: this.active() === '' ? undefined : this.active() === 'true',
      emailVerified: this.verified() === '' ? undefined : this.verified() === 'true',
      role: this.role() || undefined,
    };
  }
}
