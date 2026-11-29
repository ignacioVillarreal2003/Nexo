import {Routes} from '@angular/router';

export const FEED_ROUTES: Routes = [
  {
    path: '',
    loadComponent: () => import('./layout/feed-layout.component').then((m) => m.FeedLayoutComponent),
    children: [
      {path: '', pathMatch: 'full', redirectTo: 'my-day'},
      {
        path: 'my-day',
        loadComponent: () => import('./my-day/my-day.component').then((m) => m.MyDayComponent),
      },
      {
        path: 'explore',
        loadComponent: () => import('./explore/explore.component').then((m) => m.ExploreComponent),
      },
      {
        path: 'explore/:slug',
        loadComponent: () => import('./explore/topic-detail.component').then((m) => m.TopicDetailComponent),
      },
      {
        path: 'news/:id',
        loadComponent: () => import('./news/news-detail.component').then((m) => m.NewsDetailComponent),
      },
      {
        path: 'topics',
        loadComponent: () => import('./my-topics/my-topics.component').then((m) => m.MyTopicsComponent),
      },
      {
        path: 'history',
        loadComponent: () => import('./history/history.component').then((m) => m.HistoryComponent),
      },
    ],
  },
];
