import {Routes} from '@angular/router';
import {permissionGuard} from '@core/guards/authentication';
import {ADMIN_PERMISSIONS} from '@core/models/admin';

export const ADMIN_ROUTES: Routes = [
  {
    path: '',
    canActivate: [permissionGuard(...ADMIN_PERMISSIONS)],
    loadComponent: () =>
      import('./admin-layout/admin-layout.component').then((m) => m.AdminLayoutComponent),
    children: [
      {path: '', pathMatch: 'full', loadComponent: () => import('./admin-home.component').then((m) => m.AdminHomeComponent)},
      {
        path: 'overview',
        canActivate: [permissionGuard('PIPELINE_READ', 'DELIVERY_MANAGE', 'STATISTICS_READ')],
        loadComponent: () =>
          import('./pipeline/pipeline-admin.component').then((m) => m.PipelineAdminComponent),
      },
      {
        path: 'catalog',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./catalog/catalog-admin.component').then((m) => m.CatalogAdminComponent),
      },
      {
        path: 'catalog/topics/new',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./catalog/topic-editor.component').then((m) => m.TopicEditorComponent),
      },
      {
        path: 'catalog/topics/:id',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./catalog/topic-editor.component').then((m) => m.TopicEditorComponent),
      },
      {
        path: 'catalog/categories/new',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./catalog/category-editor.component').then((m) => m.CategoryEditorComponent),
      },
      {
        path: 'catalog/categories/:id',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./catalog/category-editor.component').then((m) => m.CategoryEditorComponent),
      },
      {
        path: 'sources',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./sources/sources-admin.component').then((m) => m.SourcesAdminComponent),
      },
      {
        path: 'sources/new',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./sources/source-editor.component').then((m) => m.SourceEditorComponent),
      },
      {
        path: 'sources/:id',
        canActivate: [permissionGuard('TOPIC_MANAGE')],
        loadComponent: () => import('./sources/source-editor.component').then((m) => m.SourceEditorComponent),
      },
      {
        path: 'contents',
        canActivate: [permissionGuard('CONTENT_REVIEW')],
        loadComponent: () => import('./contents/contents-admin.component').then((m) => m.ContentsAdminComponent),
      },
      {
        path: 'contents/:id',
        canActivate: [permissionGuard('CONTENT_REVIEW')],
        loadComponent: () => import('./contents/content-detail.component').then((m) => m.ContentDetailComponent),
      },
      {
        path: 'users',
        canActivate: [permissionGuard('USER_READ')],
        loadComponent: () =>
          import('./users/users-list.component').then((m) => m.UsersListComponent),
      },
      {
        path: 'users/new',
        canActivate: [permissionGuard('USER_CREATE')],
        loadComponent: () =>
          import('./users/user-create.component').then((m) => m.UserCreateComponent),
      },
      {
        path: 'users/:id',
        canActivate: [permissionGuard('USER_READ')],
        loadComponent: () =>
          import('./users/user-detail.component').then((m) => m.UserDetailComponent),
      },
      {
        path: 'audit',
        canActivate: [permissionGuard('AUDIT_READ')],
        loadComponent: () => import('./audit/audit.component').then((m) => m.AuditComponent),
      },
    ],
  },
];
