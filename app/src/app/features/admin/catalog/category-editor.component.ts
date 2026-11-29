import {ChangeDetectionStrategy, Component, OnInit, inject, input, signal} from '@angular/core';
import {toSignal} from '@angular/core/rxjs-interop';
import {FormBuilder, ReactiveFormsModule, Validators} from '@angular/forms';
import {Router, RouterLink} from '@angular/router';
import {AppError} from '@core/models/api.model';
import {Category} from '@core/models/catalog';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {TextFieldComponent} from '@shared/ui/form-field/text-field.component';
import {TextareaComponent} from '@shared/ui/form-field/textarea.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {CATEGORY_ICONS, TopicBadgeComponent} from '@features/feed/ui/topic-badge.component';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const CATALOG = '/admin/catalog';

@Component({
  selector: 'app-category-editor',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, RouterLink, BadgeComponent, ButtonComponent, EmptyStateComponent, IconComponent,
    PageHeaderComponent, SkeletonComponent, TextFieldComponent, TextareaComponent, TopicBadgeComponent,
    TranslatePipe],
  templateUrl: './category-editor.component.html',
  styleUrl: '../nexo-ui/admin-form.scss',
})
export class CategoryEditorComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  readonly id = input<string>();
  readonly catalogLink = CATALOG;
  readonly icons = CATEGORY_ICONS;
  readonly tone = statusTone;

  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly saving = signal(false);
  readonly toggling = signal(false);
  readonly category = signal<Category | null>(null);

  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
    description: [''],
    icon: [CATEGORY_ICONS[0]],
  });
  private nextSortOrder = 1;

  readonly value = toSignal(this.form.valueChanges, {initialValue: this.form.getRawValue()});

  ngOnInit(): void {
    this.admin.categories().subscribe({
      next: (categories) => {
        const id = this.id();
        const category = id ? categories.find((c) => c.id === id) ?? null : null;
        if (id && !category) {
          this.notFound.set(true);
        } else if (category) {
          this.category.set(category);
          this.form.setValue({
            name: category.name,
            description: category.description ?? '',
            icon: category.icon ?? CATEGORY_ICONS[0],
          });
        } else {
          this.nextSortOrder = Math.max(0, ...categories.map((c) => c.sortOrder)) + 1;
        }
        this.loading.set(false);
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.toast.error(e.message);
      },
    });
  }

  selectIcon(icon: string): void {
    this.form.controls.icon.setValue(icon);
  }

  toggleStatus(): void {
    const current = this.category();
    if (!current) {
      return;
    }
    this.toggling.set(true);
    this.admin.categoryStatus(current.id, current.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE').subscribe({
      next: (updated) => {
        this.category.set(updated);
        this.toggling.set(false);
        this.toast.success(this.i18n.translate('admin.catalog.statusChanged'));
      },
      error: (e: AppError) => {
        this.toggling.set(false);
        this.toast.error(e.message);
      },
    });
  }

  save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const current = this.category();
    this.saving.set(true);
    this.admin
      .saveCategory(current?.id ?? null, {
        name: v.name.trim(),
        description: v.description.trim() || null,
        icon: v.icon || null,
        sortOrder: current?.sortOrder ?? this.nextSortOrder,
        slug: current?.slug ?? null,
      })
      .subscribe({
        next: () => {
          this.toast.success(this.i18n.translate('admin.catalog.saved'));
          this.router.navigateByUrl(CATALOG);
        },
        error: (e: AppError) => {
          this.saving.set(false);
          this.toast.error(e.message);
        },
      });
  }
}
