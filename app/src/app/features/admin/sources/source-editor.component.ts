import {ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal} from '@angular/core';
import {toSignal} from '@angular/core/rxjs-interop';
import {FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators} from '@angular/forms';
import {Router, RouterLink} from '@angular/router';
import {AppError} from '@core/models/api.model';
import {SOURCE_TYPES, Source, SourceSuggestion, SourceType} from '@core/models/catalog';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {NumberStepperComponent} from '@shared/ui/form-field/number-stepper.component';
import {SelectFieldComponent, SelectOption} from '@shared/ui/form-field/select-field.component';
import {TextFieldComponent} from '@shared/ui/form-field/text-field.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {IconName} from '@shared/ui/icon/icons';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const SOURCES = '/admin/sources';

const URL_EXAMPLES: Record<SourceType, string> = {
  RSS: 'https://feeds.bbci.co.uk/mundo/rss.xml',
  RSS_SEARCH: 'https://news.google.com/rss/search?q={query}&hl=es',
  ARXIV: 'https://export.arxiv.org/api/query',
  HACKERNEWS: 'https://hn.algolia.com/api/v1/search_by_date',
  NEWSAPI: 'https://newsapi.org/v2/everything',
};

type CreationMode = 'ai' | 'manual';

const MODES: ReadonlyArray<{id: CreationMode; icon: IconName; title: string; description: string}> = [
  {id: 'ai', icon: 'sparkles', title: 'admin.sources.mode.ai.title', description: 'admin.sources.mode.ai.description'},
  {id: 'manual', icon: 'edit', title: 'admin.sources.mode.manual.title',
    description: 'admin.sources.mode.manual.description'},
];

@Component({
  selector: 'app-source-editor',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, RouterLink, BadgeComponent, ButtonComponent, EmptyStateComponent, IconComponent,
    NumberStepperComponent, PageHeaderComponent, SelectFieldComponent, SkeletonComponent, TextFieldComponent, TranslatePipe],
  templateUrl: './source-editor.component.html',
  styleUrl: '../nexo-ui/admin-form.scss',
})
export class SourceEditorComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  readonly id = input<string>();
  readonly sourcesLink = SOURCES;
  readonly tone = statusTone;
  readonly types = SOURCE_TYPES;
  readonly modes = MODES;

  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly saving = signal(false);
  readonly toggling = signal(false);
  readonly source = signal<Source | null>(null);
  readonly mode = signal<CreationMode>('ai');
  readonly detecting = signal(false);
  readonly detected = signal(false);
  readonly pageUrl = new FormControl('', {nonNullable: true});
  readonly aiForm = new FormGroup({url: this.pageUrl});

  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
    type: ['RSS' as SourceType, Validators.required],
    url: ['', Validators.required],
    maxItems: [15, [Validators.required, Validators.min(1), Validators.max(100)]],
    language: [''],
    minPoints: [20],
  });

  readonly value = toSignal(this.form.valueChanges, {initialValue: this.form.getRawValue()});
  readonly urlExample = computed(() => URL_EXAMPLES[this.value().type ?? 'RSS']);
  readonly isHackerNews = computed(() => this.value().type === 'HACKERNEWS');
  readonly showForm = computed(() => !!this.id() || this.mode() === 'manual' || this.detected());
  readonly languageOptions = computed<SelectOption[]>(() => [
    {value: '', label: this.i18n.translate('admin.sources.language.any')},
    {value: 'es', label: this.i18n.translate('admin.sources.language.es')},
    {value: 'en', label: this.i18n.translate('admin.sources.language.en')},
  ]);

  ngOnInit(): void {
    const id = this.id();
    if (!id) {
      this.loading.set(false);
      return;
    }
    this.mode.set('manual');
    this.admin.sources().subscribe({
      next: (sources) => {
        const source = sources.find((s) => s.id === id) ?? null;
        this.notFound.set(!source);
        if (source) {
          this.source.set(source);
          this.form.setValue({
            name: source.name,
            type: source.type,
            url: source.url,
            maxItems: source.maxItems,
            language: source.language ?? '',
            minPoints: source.minPoints ?? 20,
          });
        }
        this.loading.set(false);
      },
      error: (e: AppError) => {
        this.loading.set(false);
        this.toast.error(e.message);
      },
    });
  }

  detect(): void {
    const url = this.pageUrl.value.trim();
    if (!url) {
      return;
    }
    this.detecting.set(true);
    this.admin.suggestSource(url).subscribe({
      next: (suggestion) => {
        this.apply(suggestion);
        this.detecting.set(false);
        this.detected.set(true);
        this.toast.success(this.i18n.translate('admin.sources.ai.filled'));
      },
      error: (e: AppError) => {
        this.detecting.set(false);
        this.toast.error(e.message);
      },
    });
  }

  toggleStatus(): void {
    const current = this.source();
    if (!current) {
      return;
    }
    this.toggling.set(true);
    this.admin.sourceStatus(current.id, current.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE').subscribe({
      next: (updated) => {
        this.source.set(updated);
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
    const v = this.form.getRawValue();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    this.admin
      .saveSource(this.source()?.id ?? null, {
        name: v.name.trim(),
        type: v.type,
        url: v.url.trim(),
        maxItems: v.maxItems,
        language: v.language || null,
        minPoints: v.type === 'HACKERNEWS' ? v.minPoints : null,
      })
      .subscribe({
        next: () => {
          this.toast.success(this.i18n.translate('admin.sources.saved'));
          this.router.navigateByUrl(SOURCES);
        },
        error: (e: AppError) => {
          this.saving.set(false);
          this.toast.error(e.message);
        },
      });
  }

  private apply(suggestion: SourceSuggestion): void {
    this.form.patchValue({
      name: suggestion.name,
      type: suggestion.type,
      url: suggestion.url,
      maxItems: suggestion.maxItems,
      language: suggestion.language ?? '',
      minPoints: suggestion.minPoints ?? 20,
    });
    this.form.markAsDirty();
  }
}
