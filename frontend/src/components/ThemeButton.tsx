import { useTheme } from '../theme'
import { Icon } from './Icon'

export function ThemeButton() {
  const { theme, switchTheme } = useTheme()
  const label = theme === 'light' ? 'Use dark theme' : 'Use light theme'
  return (
    <button type="button" className="quiet square" aria-label={label} title={label} onClick={switchTheme}>
      <Icon name={theme === 'light' ? 'moon' : 'sun'} />
    </button>
  )
}
