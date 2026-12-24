/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        ink: { 50: '#f5f7fa', 100: '#e8edf3', 200: '#d0dae6', 300: '#aebdce', 400: '#5f7288', 500: '#52657a', 600: '#3f5268', 700: '#2b3b4f', 800: '#172435', 900: '#0b1220' },
        brand: { 50: '#effaf8', 100: '#d6f3ee', 200: '#aee6dd', 300: '#75d2c5', 500: '#119c8b', 600: '#0d7f73', 700: '#0b665d', 800: '#0b514b', 900: '#0a423e' },
        sand: { 50: '#fbfaf7', 100: '#f5f2ea', 200: '#ebe5d6', 300: '#ddd3bd', 400: '#c3b38f', 600: '#8d7a52' },
        coral: '#c0412e',
        signal: { 50: '#fff7ed', 500: '#f59e0b', 700: '#b45309' },
      },
      boxShadow: {
        soft: '0 24px 60px -24px rgba(11,18,32,0.28)',
        card: '0 1px 2px rgba(11,18,32,0.04), 0 10px 30px -18px rgba(11,18,32,0.16)',
        float: '0 2px 4px rgba(11,18,32,0.04), 0 18px 46px -20px rgba(11,18,32,0.30)',
        inset: 'inset 0 1px 0 rgba(255,255,255,0.65)',
      },
      borderRadius: { xl: '0.875rem', '2xl': '1.125rem', '3xl': '1.5rem' },
      fontFamily: {
        sans: ['"Plus Jakarta Sans Variable"', 'Inter', 'system-ui', 'sans-serif'],
        display: ['"Fraunces Variable"', 'Georgia', 'serif'],
      },
      transitionTimingFunction: { spring: 'cubic-bezier(.22,1,.36,1)' },
    },
  },
  plugins: [],
};
