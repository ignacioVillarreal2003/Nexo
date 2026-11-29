import {ChangeDetectionStrategy, Component, OnInit, inject, input, signal} from '@angular/core';
import {DatePipe, DecimalPipe} from '@angular/common';
import {FormBuilder, ReactiveFormsModule} from '@angular/forms';
import {Router, RouterLink} from '@angular/router';
import {AppError} from '@core/models/api.model';
import {ContentItem, ContentStatus} from '@core/models/pipeline';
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
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const CONTENTS = '/admin/contents';

@Component({
  selector: 'app-content-detail',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, ReactiveFormsModule, RouterLink, BadgeComponent, ButtonComponent, EmptyStateComponent,
    IconComponent, PageHeaderComponent, SkeletonComponent, TextFieldComponent, TextareaComponent, TranslatePipe],
  templateUrl: './content-detail.component.html',
  styleUrl: '../nexo-ui/admin-form.scss',
})
export class ContentDetailComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  readonly id = input.required<string>();
  readonly contentsLink = CONTENTS;
  readonly tone = statusTone;

  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly saving = signal<ContentStatus | 'SAVE' | null>(null);
  readonly item = signal<ContentItem | null>(null);
  readonly form = inject(FormBuilder).nonNullable.group({title: [''], summary: ['']});

  ngOnInit(): void {
    this.admin.content(this.id()).subscribe({
      next: (item) => {
        this.item.set(item);
        this.form.setValue({title: item.title, summary: item.summary});
        this.loading.set(false);
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.notFound.set(e.status === 404);
        if (e.status !== 404) {
          this.toast.error(e.message);
        }
      },
    });
  }

  save(status: ContentStatus | null): void {
    const current = this.item();
    if (!current) {
      return;
    }
    this.saving.set(status ?? 'SAVE');
    const {title, summary} = this.form.getRawValue();
    this.admin.reviewContent(current.id, {title, summary, status: status ?? undefined}).subscribe({
      next: (updated) => {
        this.item.set(updated);
        this.saving.set(null);
        this.form.markAsPristine();
        this.toast.success(this.i18n.translate('admin.contents.saved'));
        if (!status) {
          this.router.navigateByUrl(CONTENTS);
        }
      },
      error: (e: AppError) => {
        this.saving.set(null);
        this.toast.error(e.message);
      },
    });
  }
}
