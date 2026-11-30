export function appIdentity(value: string | undefined) {
  const variant = value ?? 'development'

  if (variant !== 'development' && variant !== 'preview' && variant !== 'production') {
    throw new Error(`Unknown APP_VARIANT: ${variant}`)
  }

  const suffix = variant === 'production' ? '' : variant === 'development' ? '.dev' : '.preview'

  return {
    variant,
    name:
      variant === 'production'
        ? 'Tension'
        : variant === 'development'
          ? 'Tension Dev'
          : 'Tension Preview',
    androidPackage: `app.tension.android${suffix}`,
    scheme:
      variant === 'production'
        ? 'tension'
        : variant === 'development'
          ? 'tension-dev'
          : 'tension-preview',
  }
}
