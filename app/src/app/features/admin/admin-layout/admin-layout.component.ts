import {ChangeDetectionStrategy, Component, computed, inject, signal} from '@angular/core';
import {RouterOutlet} from '@angular/router';
import {AuthenticationService} from '@core/services/authentication/authentication.service';
import {TranslationService} from '@core/services/i18n';
import {IconRailComponent, RailItem} from '@shared/ui/icon-rail/icon-rail.component';
import {IconName} from '@shared/ui/icon/icons';

interface AdminTab {
  labelKey: string;
  link: string;
  icon: IconName;
  permissions: string[];
}

const TABS: AdminTab[] = [
  {
    labelKey: 'admin.tab.pipeline',
    link: 'overview',
    icon: 'database',
    permissions: ['PIPELINE_READ', 'DELIVERY_MANAGE', 'STATISTICS_READ'],
  },
  {labelKey: 'admin.tab.catalog', link: 'catalog', icon: 'grid', permissions: ['TOPIC_MANAGE']},
  {labelKey: 'admin.tab.sources', link: 'sources', icon: 'link', permissions: ['TOPIC_MANAGE']},
  {labelKey: 'admin.tab.contents', link: 'contents', icon: 'file-text', permissions: ['CONTENT_REVIEW']},
  {labelKey: 'admin.tab.users', link: 'users', icon: 'users', permissions: ['USER_READ']},
  {labelKey: 'admin.tab.audit', link: 'audit', icon: 'history', permissions: ['AUDIT_READ']},
];

const PIN_STORAGE_KEY = 'nexo.admin.railPinned';

@Component({
  selector: 'app-admin-layout',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, IconRailComponent],
  templateUrl: './admin-layout.component.html',
  styleUrl: './admin-layout.component.scss',
})
export class AdminLayoutComponent {
  private readonly auth = inject(AuthenticationService);
  private readonly i18n = inject(TranslationService);

  readonly railItems = computed<RailItem[]>(() => {
    const perms = this.auth.permissions();
    return TABS.filter((tab) => tab.permissions.some((permission) => perms.has(permission))).map((tab) => ({
      label: this.i18n.translate(tab.labelKey),
      link: tab.link,
      icon: tab.icon,
    }));
  });

  readonly title = computed(() => this.i18n.translate('nav.admin'));
  readonly expandLabel = computed(() => this.i18n.translate('admin.rail.pin'));
  readonly collapseLabel = computed(() => this.i18n.translate('admin.rail.unpin'));

  readonly railStorageKey = PIN_STORAGE_KEY;
  readonly expanded = signal(localStorage.getItem(PIN_STORAGE_KEY) === 'true');
}
