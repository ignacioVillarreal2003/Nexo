export type DeliveryRelation = 'NEW' | 'UPDATE';

export interface Subscription {
  readonly id: string;
  readonly topicId: string;
  readonly topicName: string | null;
  readonly topicSlug: string | null;
  readonly topicIcon: string | null;
  readonly categoryName: string | null;
  readonly subscribedAt: string;
}

export interface DeliverySettings {
  readonly timezone: string;
  readonly deliveryHour: number;
  readonly paused: boolean;
}

export interface FeedItem {
  readonly id: string;
  readonly contentId: string;
  readonly topicId: string;
  readonly topicName: string | null;
  readonly deliveryDate: string;
  readonly deliveredAt: string;
  readonly readAt: string | null;
  readonly title: string;
  readonly summary: string;
  readonly titleEn: string | null;
  readonly summaryEn: string | null;
  readonly detailedSummary: string | null;
  readonly detailedSummaryEn: string | null;
  readonly keyPoints: string[] | null;
  readonly keyPointsEn: string[] | null;
  readonly whyItMatters: string | null;
  readonly whyItMattersEn: string | null;
  readonly readingMinutes: number | null;
  readonly originalUrl: string;
  readonly sourceName: string | null;
  readonly imageUrl: string | null;
  readonly publicationDate: string | null;
  readonly collectedAt: string | null;
  readonly relation: DeliveryRelation;
}

export interface TopicCount {
  readonly topicId: string;
  readonly topicName: string | null;
  readonly count: number;
}

export interface DayView {
  readonly date: string;
  readonly today: string;
  readonly topics: readonly TopicCount[];
  readonly items: readonly FeedItem[];
}

export interface HistoryQuery {
  topicId?: string;
  from?: string;
  to?: string;
  read?: boolean;
  search?: string;
  page?: number;
  size?: number;
}
