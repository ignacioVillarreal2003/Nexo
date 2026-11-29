import {ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal} from '@angular/core';
import {toSignal} from '@angular/core/rxjs-interop';
import {FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators} from '@angular/forms';
import {Router, RouterLink} from '@angular/router';
import {concatMap, forkJoin, from, of, switchMap, tap, toArray} from 'rxjs';
import {AppError} from '@core/models/api.model';
import {
  Category,
  Source,
  SuggestedNewSource,
  TopicDetail,
  TopicSuggestion,
  TopicSuggestionScope,
} from '@core/models/catalog';
import {TranslationService} from '@core/services/i18n';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ToastService} from '@core/services/toast.service';
import {BadgeComponent} from '@shared/ui/badge/badge.component';
import {ButtonComponent} from '@shared/ui/button/button.component';
import {EmptyStateComponent} from '@shared/ui/empty-state/empty-state.component';
import {NumberStepperComponent} from '@shared/ui/form-field/number-stepper.component';
import {SelectFieldComponent, SelectOption} from '@shared/ui/form-field/select-field.component';
import {TextFieldComponent} from '@shared/ui/form-field/text-field.component';
import {TextareaComponent} from '@shared/ui/form-field/textarea.component';
import {IconComponent} from '@shared/ui/icon/icon.component';
import {IconName} from '@shared/ui/icon/icons';
import {PageHeaderComponent} from '@shared/ui/page-header/page-header.component';
import {SkeletonComponent} from '@shared/ui/skeleton/skeleton.component';
import {NexoAdminService} from '../data/nexo-admin.service';
import {statusTone} from '../nexo-ui/status-tone';

const CATALOG = '/admin/catalog';
const DEFAULT_SOURCE = 'Google News (ES)';

type CreationMode = 'ai' | 'manual';

const MODES: ReadonlyArray<{id: CreationMode; icon: IconName; title: string; description: string}> = [
  {id: 'ai', icon: 'sparkles', title: 'admin.catalog.mode.ai.title', description: 'admin.catalog.mode.ai.description'},
  {id: 'manual', icon: 'edit', title: 'admin.catalog.mode.manual.title',
    description: 'admin.catalog.mode.manual.description'},
];

@Component({
  selector: 'app-topic-editor',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, RouterLink, BadgeComponent, ButtonComponent, EmptyStateComponent, IconComponent,
    NumberStepperComponent, PageHeaderComponent, SelectFieldComponent, SkeletonComponent, TextFieldComponent, TextareaComponent,
    TranslatePipe],
  templateUrl: './topic-editor.component.html',
  styleUrl: '../nexo-ui/admin-form.scss',
})
export class TopicEditorComponent implements OnInit {
  private readonly admin = inject(NexoAdminService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly i18n = inject(TranslationService);

  readonly id = input<string>();
  readonly catalogLink = CATALOG;
  readonly tone = statusTone;
  readonly modes = MODES;

  readonly loading = signal(true);
  readonly notFound = signal(false);
  readonly saving = signal(false);
  readonly toggling = signal(false);
  readonly detail = signal<TopicDetail | null>(null);
  readonly categories = signal<Category[]>([]);
  readonly sources = signal<Source[]>([]);
  readonly selected = signal<ReadonlySet<string>>(new Set());
  readonly keywords = signal<readonly string[]>([]);
  readonly mode = signal<CreationMode>('ai');
  readonly generated = signal(false);
  readonly generating = signal<TopicSuggestionScope | null>(null);
  readonly newSources = signal<readonly SuggestedNewSource[]>([]);
  readonly selectedNew = signal<ReadonlySet<string>>(new Set());
  readonly aiForm = new FormGroup({
    name: new FormControl('', {nonNullable: true, validators: [Validators.required, Validators.minLength(2)]}),
    idea: new FormControl('', {nonNullable: true}),
  });

  readonly categoryOptions = computed<SelectOption[]>(() =>
    this.categories().map((c) => ({value: c.id, label: c.name})),
  );

  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(120)]],
    categoryId: ['', Validators.required],
    description: [''],
    searchQuery: [''],
    minimumRelevance: ['0.55'],
    maximumItemsPerRun: [100],
    arxivCategories: [''],
  });

  private readonly value = toSignal(this.form.valueChanges, {initialValue: this.form.getRawValue()});
  readonly category = computed(() => this.categories().find((c) => c.id === this.value().categoryId) ?? null);
  readonly showForm = computed(() => !!this.id() || this.mode() === 'manual' || this.generated());
  readonly selectedCount = computed(() => this.selected().size + this.selectedNew().size);

  ngOnInit(): void {
    const id = this.id();
    if (id) {
      this.mode.set('manual');
    }
    forkJoin({
      categories: this.admin.categories(),
      sources: this.admin.sources(),
      detail: id ? this.admin.topicDetail(id) : of(null),
    }).subscribe({
      next: ({categories, sources, detail}) => {
        this.categories.set(categories);
        this.sources.set(sources);
        this.detail.set(detail);
        this.fill(detail, categories, sources);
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

  onKeywordKey(event: KeyboardEvent, input: HTMLInputElement): void {
    if (event.key === 'Enter' || event.key === ',') {
      event.preventDefault();
      this.commitKeyword(input);
    } else if (event.key === 'Backspace' && !input.value && this.keywords().length) {
      this.keywords.update((list) => list.slice(0, -1));
    }
  }

  commitKeyword(input: HTMLInputElement): void {
    const additions = input.value.split(',').map((k) => k.trim()).filter(Boolean);
    input.value = '';
    if (additions.length) {
      this.keywords.update((list) => [...new Set([...list, ...additions])]);
    }
  }

  removeKeyword(keyword: string): void {
    this.keywords.update((list) => list.filter((k) => k !== keyword));
  }

  toggleSource(id: string): void {
    this.selected.update((set) => {
      const next = new Set(set);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  toggleNewSource(url: string): void {
    this.selectedNew.update((set) => {
      const next = new Set(set);
      if (!next.delete(url)) {
        next.add(url);
      }
      return next;
    });
  }

  generate(scope: TopicSuggestionScope): void {
    const name = (scope === 'ALL' ? this.aiForm.controls.name.value : this.form.controls.name.value).trim();
    if (name.length < 2) {
      this.form.controls.name.markAsTouched();
      this.aiForm.controls.name.markAsTouched();
      return;
    }
    this.generating.set(scope);
    this.admin
      .suggestTopic({
        name,
        idea: scope === 'ALL' ? this.aiForm.controls.idea.value.trim() || null : null,
        description: this.form.controls.description.value || null,
        keywords: [...this.keywords()],
        scope,
        categories: this.categories().map((c) => ({id: c.id, name: c.name})),
        sources: this.sources().map((s) => ({id: s.id, name: s.name, type: s.type, url: s.url, language: s.language})),
        selectedSourceIds: [...this.selected()],
      })
      .subscribe({
        next: (suggestion) => {
          this.generating.set(null);
          this.apply(scope, name, suggestion);
        },
        error: (e: AppError) => {
          this.generating.set(null);
          this.toast.error(e.message);
        },
      });
  }

  toggleStatus(): void {
    const current = this.detail();
    if (!current) {
      return;
    }
    this.toggling.set(true);
    this.admin.topicStatus(current.topic.id, current.topic.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE').subscribe({
      next: (updated) => {
        this.detail.set(updated);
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
    this.saving.set(true);
    const pending = this.newSources().filter((s) => this.selectedNew().has(s.url));
    // One at a time, each kept as an existing selected source: if anything fails, saving again does not repeat them.
    from(pending)
      .pipe(
        concatMap((s) => this.admin.saveSource(null, {
          name: s.name, type: s.type, url: s.url, maxItems: s.maxItems, language: s.language, minPoints: s.minPoints,
        }).pipe(tap((created) => this.keepCreated(s.url, created)))),
        toArray(),
        switchMap(() => this.admin.saveTopic(this.detail()?.topic.id ?? null, {
        categoryId: v.categoryId,
        name: v.name.trim(),
        slug: this.detail()?.topic.slug ?? null,
        icon: this.category()?.icon ?? null,
        description: v.description.trim() || null,
        keywords: [...this.keywords()],
        searchQuery: v.searchQuery.trim() || null,
        minimumRelevance: Number(v.minimumRelevance),
        maximumItemsPerRun: v.maximumItemsPerRun,
        arxivCategories: v.arxivCategories.trim() || null,
        sourceIds: [...this.selected()],
      })),
      )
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

  private keepCreated(suggestedUrl: string, created: Source): void {
    this.sources.update((list) => [...list, created]);
    this.selected.update((set) => new Set([...set, created.id]));
    this.newSources.update((list) => list.filter((n) => n.url !== suggestedUrl));
    this.selectedNew.update((set) => new Set([...set].filter((url) => url !== suggestedUrl)));
  }

  private fill(detail: TopicDetail | null, categories: Category[], sources: Source[]): void {
    if (!detail) {
      this.form.controls.categoryId.setValue(categories[0]?.id ?? '');
      this.selected.set(new Set(sources.filter((s) => s.name === DEFAULT_SOURCE).map((s) => s.id)));
      return;
    }
    const {topic} = detail;
    this.form.setValue({
      name: topic.name,
      categoryId: topic.categoryId,
      description: topic.description ?? '',
      searchQuery: detail.searchQuery ?? '',
      minimumRelevance: String(detail.minimumRelevance),
      maximumItemsPerRun: detail.maximumItemsPerRun,
      arxivCategories: detail.arxivCategories ?? '',
    });
    this.keywords.set(topic.keywords);
    this.selected.set(new Set(detail.sourceIds));
  }

  private apply(scope: TopicSuggestionScope, name: string, s: TopicSuggestion): void {
    if (scope === 'ALL' || scope === 'GENERAL') {
      this.form.patchValue({description: s.description});
    }
    if (scope === 'GENERAL') {
      this.form.patchValue({name: s.name || name});
    }
    if (scope === 'ALL' || scope === 'DETAILS') {
      this.form.patchValue({
        searchQuery: s.searchQuery,
        minimumRelevance: String(s.minimumRelevance),
        arxivCategories: s.arxivCategories ?? '',
      });
      this.keywords.set(s.keywords);
    }
    if (scope === 'ALL') {
      this.form.patchValue({name, ...(s.categoryId ? {categoryId: s.categoryId} : {})});
      this.selected.set(new Set(s.existingSourceIds));
    } else if (scope === 'SOURCES') {
      this.selected.update((set) => new Set([...set, ...s.existingSourceIds]));
    }
    if (scope !== 'DETAILS') {
      const known = new Set(this.newSources().map((n) => n.url));
      const fresh = s.newSources.filter((n) => !known.has(n.url));
      this.newSources.update((list) => [...list, ...fresh]);
      this.selectedNew.update((set) => new Set([...set, ...fresh.map((n) => n.url)]));
    }
    this.generated.set(true);
    this.form.markAsDirty();
    this.toast.success(scope === 'SOURCES'
      ? this.i18n.translate('admin.catalog.ai.sourcesFound', {count: s.existingSourceIds.length + s.newSources.length})
      : this.i18n.translate('admin.catalog.ai.filled'));
  }
}
