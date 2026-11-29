import {effect, inject, untracked} from '@angular/core';
import {ActivatedRoute, ParamMap, Router} from '@angular/router';

export type UrlStateValue = string | number | null | undefined;

export function syncUrlState(read: () => Record<string, UrlStateValue>): ParamMap {
  const router = inject(Router);
  const route = inject(ActivatedRoute);
  const initial = route.snapshot.queryParamMap;

  effect(() => {
    const queryParams: Record<string, string | null> = {};
    for (const [key, value] of Object.entries(read())) {
      queryParams[key] = value === null || value === undefined || value === '' ? null : String(value);
    }
    untracked(() => router.navigate([], {relativeTo: route, queryParams, queryParamsHandling: 'merge', replaceUrl: true}));
  });
  return initial;
}

export function pageFromUrl(params: ParamMap): number {
  const page = Number(params.get('page'));
  return Number.isInteger(page) && page > 1 ? page - 1 : 0;
}

export function pageToUrl(page: number): number | null {
  return page > 0 ? page + 1 : null;
}
