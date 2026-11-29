import {ChangeDetectionStrategy, Component, computed, inject, signal} from '@angular/core';
import {
  CONFIGURABLE_NOTIFICATION_CATEGORIES,
  MANDATORY_NOTIFICATION_CATEGORIES,
  NotificationCategory,
  NotificationPreferences,
  NotificationPreferencesUpdate,
} from '@core/models/notifications';
import {NotificationService} from '@features/notifications/data/notification.service';
import {
  NotificationPreferencesFormComponent,
  PreferenceCategoryRow,
} from '@features/notifications/ui/notification-preferences-form.component';
import {AppError} from '@core/models/api.model';
import {ToastService} from '@core/services/toast.service';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {CardComponent} from '@shared/ui/card/card.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {SpinnerComponent} from '@shared/ui/spinner/spinner.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';

@Component({
  selector: 'app-notification-preferences',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    CardComponent,
    EmptyStateComponent,
    PageHeaderComponent,
    SpinnerComponent,
    NotificationPreferencesFormComponent,
    TranslatePipe,
  ],
  template: `
    <app-page-header [title]="'settings.notifications.title' | t"/>

    @if (loading()) {
      <div class="np__loading"><app-spinner/></div>
    } @else if (!preferences()) {
      <app-empty-state icon="alert-circle" [title]="'common.error' | t"/>
    } @else {
      <app-card>
        <app-notification-preferences-form
          [categories]="categories()"
          [preferences]="preferences()"
          [saving]="saving()"
          (saved)="save($event)"
        />
      </app-card>
    }
  `,
  styles: [
    `      .np__loading {
        display: grid;
        place-items: center;
        padding: var(--space-section);
      }
    `,
  ],
})
export class NotificationPreferencesComponent {
  private readonly notifications = inject(NotificationService);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly preferences = signal<NotificationPreferences | null>(null);

  readonly categories = computed<PreferenceCategoryRow[]>(() => [
    ...CONFIGURABLE_NOTIFICATION_CATEGORIES.map((code) => this.row(code, false)),
    ...MANDATORY_NOTIFICATION_CATEGORIES.map((code) => this.row(code, true)),
  ]);

  private row(code: NotificationCategory, mandatory: boolean): PreferenceCategoryRow {
    return {
      code,
      label: this.i18n.translate(`settings.notifications.categories.${code}`),
      description: this.i18n.translate(`settings.notifications.categoryHint.${code}`),
      mandatory,
    };
  }

  constructor() {
    this.notifications.preferences().subscribe({
      next: (prefs) => {
        this.preferences.set(prefs);
        this.loading.set(false);
      },
      error: (err: AppError) => {
        this.loading.set(false);
        this.toast.error(err.message);
      },
    });
  }

  save(patch: NotificationPreferencesUpdate): void {
    this.saving.set(true);
    this.notifications.updatePreferences(patch).subscribe({
      next: (prefs) => {
        this.preferences.set(prefs);
        this.saving.set(false);
        this.toast.success(this.i18n.translate('settings.notifications.toast.updated'));
      },
      error: (err: AppError) => {
        this.saving.set(false);
        this.toast.error(err.message);
      },
    });
  }
}
