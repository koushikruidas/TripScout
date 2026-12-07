// TripScout v3 Tailwind preset. Usage: presets: [require('./design/tokens/tailwind.preset.js')]
// Mirrors tokens.json — keep the two in sync.
module.exports = {
  theme: {
    extend: {
      colors: {
        page: '#FFFFFF',
        mist: '#F7F8F6',
        subtle: '#EEF0EC',
        line: { DEFAULT: '#E5E8E3', control: '#DDE1DB' },
        ink: { DEFAULT: '#10201E', secondary: '#3C4846', muted: '#5A6663', disabled: '#8A9592' },
        brand: { DEFAULT: '#0E4B45', tint: '#EEF4F2' },
        accent: { DEFAULT: '#F0A630', ink: '#8A5200', tint: '#FFF7E8' },
        critical: { DEFAULT: '#A3271F', tint: '#FCF1EF' },
        corrected: { DEFAULT: '#2C3870', line: '#C9CEEA' },
      },
      fontFamily: {
        display: ['"Bricolage Grotesque"', 'Inter', 'sans-serif'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
        data: ['"IBM Plex Mono"', 'ui-monospace', 'monospace'],
        'bn-display': ['"Anek Bangla"', '"Noto Sans Bengali"', 'sans-serif'],
        bn: ['"Hind Siliguri"', '"Noto Sans Bengali"', 'sans-serif'],
      },
      borderRadius: { control: '12px', card: '18px', photo: '14px', hero: '28px', sheet: '24px' },
      boxShadow: { raised: '0 1px 2px rgba(16,32,30,.05), 0 12px 32px -14px rgba(16,32,30,.16)' },
      spacing: { section: '96px', 'section-sm': '48px', target: '48px', 'target-lg': '56px' },
      maxWidth: { content: '1280px' },
      transitionDuration: { fast: '160ms', base: '240ms' },
    },
  },
};
