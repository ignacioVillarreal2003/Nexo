import { AuthenticationProvider } from './enums';

export interface User {
  readonly id: string;
  readonly firstName: string;
  readonly lastName: string;
  readonly fullName: string;
  readonly email: string;
  readonly active: boolean;
  readonly emailVerified: boolean;
  readonly authenticationProvider: AuthenticationProvider;
  readonly hasPassword: boolean;
  readonly googleLinked: boolean;
  readonly googleEmail: string | null;
  readonly lastLoginAt: string | null;
  readonly roles: string[];
  readonly permissions: string[];
  readonly theme: string;
  readonly themeMode: string;
  readonly locale: string;
  readonly avatarColor: string | null;
  readonly createdAt: string;
  readonly updatedAt: string;
}
