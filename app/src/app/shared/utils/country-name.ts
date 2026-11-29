export function countryName(code: string | null | undefined, locale: string): string {
  if (!code) {
    return '';
  }
  try {
    return new Intl.DisplayNames([locale], {type: 'region'}).of(code.toUpperCase()) ?? code;
  } catch {
    return code;
  }
}
