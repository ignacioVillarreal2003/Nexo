export type CatalogStatus = 'ACTIVE' | 'INACTIVE';
export type SourceType = 'RSS' | 'RSS_SEARCH' | 'ARXIV' | 'HACKERNEWS' | 'NEWSAPI';
export type TopicKind = 'TOPIC' | 'COUNTRY' | 'OUTLET';

export const SOURCE_TYPES: readonly SourceType[] = ['RSS', 'RSS_SEARCH', 'ARXIV', 'HACKERNEWS', 'NEWSAPI'];

export interface Topic {
  readonly id: string;
  readonly categoryId: string;
  readonly categoryName: string;
  readonly slug: string;
  readonly name: string;
  readonly description: string | null;
  readonly icon: string | null;
  readonly imageUrl: string | null;
  readonly keywords: readonly string[];
  readonly status: CatalogStatus;
  readonly kind: TopicKind;
  readonly countryCode: string | null;
}

export interface Category {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly description: string | null;
  readonly icon: string | null;
  readonly imageUrl: string | null;
  readonly sortOrder: number;
  readonly status: CatalogStatus;
  readonly topics: readonly Topic[];
}

export interface TopicDetail {
  readonly topic: Topic;
  readonly searchQuery: string | null;
  readonly minimumRelevance: number;
  readonly maximumItemsPerRun: number;
  readonly arxivCategories: string | null;
  readonly sourceIds: readonly string[];
}

export interface Source {
  readonly id: string;
  readonly name: string;
  readonly type: SourceType;
  readonly url: string;
  readonly maxItems: number;
  readonly language: string | null;
  readonly minPoints: number | null;
  readonly status: CatalogStatus;
}

export interface CategoryRequest {
  name: string;
  slug?: string | null;
  description?: string | null;
  icon?: string | null;
  imageUrl?: string | null;
  sortOrder: number;
}

export interface TopicRequest {
  categoryId: string;
  name: string;
  slug?: string | null;
  description?: string | null;
  icon?: string | null;
  imageUrl?: string | null;
  keywords: string[];
  searchQuery?: string | null;
  minimumRelevance?: number;
  maximumItemsPerRun?: number;
  arxivCategories?: string | null;
  sourceIds?: string[];
}

export interface SourceRequest {
  name: string;
  type: SourceType;
  url: string;
  maxItems: number;
  language: string | null;
  minPoints: number | null;
}

export interface SourceSuggestion {
  readonly name: string;
  readonly type: SourceType;
  readonly url: string;
  readonly maxItems: number;
  readonly language: string | null;
  readonly minPoints: number | null;
  readonly mode: 'GEMINI' | 'HEURISTIC' | 'KNOWN';
}

export type TopicSuggestionScope = 'ALL' | 'GENERAL' | 'DETAILS' | 'SOURCES';

export interface TopicSuggestionRequest {
  name: string;
  idea?: string | null;
  description?: string | null;
  keywords: string[];
  scope: TopicSuggestionScope;
  categories: {id: string; name: string}[];
  sources: {id: string; name: string; type: SourceType; url: string; language: string | null}[];
  selectedSourceIds: string[];
}

export interface SuggestedNewSource extends SourceSuggestion {
  readonly pageUrl: string;
}

export interface TopicSuggestion {
  readonly name: string;
  readonly description: string;
  readonly keywords: string[];
  readonly searchQuery: string;
  readonly minimumRelevance: number;
  readonly arxivCategories: string | null;
  readonly categoryId: string | null;
  readonly existingSourceIds: string[];
  readonly newSources: SuggestedNewSource[];
  readonly mode: string;
}

export interface TopicSource {
  readonly name: string;
  readonly type: SourceType;
}

export interface ContentPreview {
  readonly id: string;
  readonly title: string;
  readonly summary: string | null;
  readonly sourceName: string | null;
  readonly originalUrl: string;
  readonly imageUrl: string | null;
  readonly publishedAt: string;
}

export interface TopicContentSummary {
  readonly publishedLast7Days: number;
  readonly latest: readonly ContentPreview[];
}
