import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { LanguageProvider } from './i18n'
import { CheckEmail } from './screens/CheckEmail'
import { Home } from './screens/Home'
import { Inbox } from './screens/Inbox'
import { Register } from './screens/Register'
import { SignIn } from './screens/SignIn'
import type { Session } from './session'

type Screen = 'home' | 'signin' | 'register' | 'checkemail' | 'inbox'

export default function App() {
  return (
    <LanguageProvider>
      <Screens />
    </LanguageProvider>
  )
}

function Screens() {
  const [screen, setScreen] = useState<Screen>('home')
  // The token stays in memory: closing or reloading the app signs the person out
  const [session, setSession] = useState<Session | null>(null)
  const [expired, setExpired] = useState(false)
  const [email, setEmail] = useState('')

  const expire = useCallback(() => {
    setSession(null)
    setExpired(true)
    setScreen('signin')
  }, [])

  useEffect(() => {
    if (!session) return
    const timer = setTimeout(expire, Math.max(0, session.expiresAt - Date.now()))
    return () => clearTimeout(timer)
  }, [session, expire])

  const go = (next: Screen) => {
    setExpired(false)
    setScreen(next)
  }

  let content: ReactNode
  if (screen === 'inbox' && session) {
    content = (
      <Inbox
        session={session}
        onExpired={expire}
        onSignOut={() => {
          setSession(null)
          go('signin')
        }}
      />
    )
  } else if (screen === 'signin' || screen === 'inbox') {
    content = (
      <SignIn
        expired={expired}
        onSignedIn={(created) => {
          setSession(created)
          go('inbox')
        }}
        onRegister={() => go('register')}
        onHome={() => go('home')}
      />
    )
  } else if (screen === 'register') {
    content = (
      <Register
        onRegistered={(address) => {
          setEmail(address)
          go('checkemail')
        }}
        onSignIn={() => go('signin')}
        onHome={() => go('home')}
      />
    )
  } else if (screen === 'checkemail') {
    content = <CheckEmail email={email} onSignIn={() => go('signin')} />
  } else {
    content = <Home onSignIn={() => go('signin')} onRegister={() => go('register')} />
  }

  // A new key on each screen change replays the entrance animation; the state above is kept
  return <div className="screen" key={screen}>{content}</div>
}
