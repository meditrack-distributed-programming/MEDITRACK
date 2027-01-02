import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { refreshSession, restoreSession, signOut } from './api'
import { canSeeAuditTrail, isOnlyAuditor } from './audit/permissions'
import { LanguageProvider } from './i18n'
import { canSeeFacilities } from './facilities/permissions'
import { AuditTrail } from './screens/AuditTrail'
import { CheckEmail } from './screens/CheckEmail'
import { Facilities } from './screens/Facilities'
import { Home } from './screens/Home'
import { referralRole } from './referrals/permissions'
import { hasOwnProfile } from './patients/permissions'
import { Inbox } from './screens/Inbox'
import { PendingReferrals } from './screens/PendingReferrals'
import { Profile } from './screens/Profile'
import { Referrals } from './screens/Referrals'
import { Register } from './screens/Register'
import { SignIn } from './screens/SignIn'
import { createSession, type Session } from './session'
import type { View } from './Shell'
import { canSeePendingList } from './tracking/permissions'

type Screen = 'home' | 'signin' | 'register' | 'checkemail' | 'app'

// People with a role in the referral process open on their referrals, an auditor on the audit
// trail and the others on the inbox
const firstView = (session: Session): View => {
  if (referralRole(session.roles)) return 'referrals'
  return isOnlyAuditor(session.roles) ? 'audit' : 'inbox'
}

export default function App() {
  return (
    <LanguageProvider>
      <Screens />
    </LanguageProvider>
  )
}

// The access token is renewed this long before it expires
const RENEW_BEFORE_MS = 60_000

function Screens() {
  const [screen, setScreen] = useState<Screen>('home')
  // The access token stays in memory; after a reload the open Keycloak session brings it back
  const [session, setSession] = useState<Session | null>(null)
  const [restoring, setRestoring] = useState(true)
  const [expired, setExpired] = useState(false)
  const [email, setEmail] = useState('')
  const [view, setView] = useState<View>('inbox')

  const expire = useCallback(() => {
    setSession(null)
    setExpired(true)
    setScreen('signin')
  }, [])

  // A new token from the refresh token; without a valid session the person signs in again
  const renew = useCallback(() => {
    refreshSession()
      .then(({ token, username, expiresIn }) => setSession(createSession(token, username, expiresIn)))
      .catch(expire)
  }, [expire])

  // Finishes a sign-in coming back from Keycloak, or restores the session after a reload
  useEffect(() => {
    restoreSession()
      .then((found) => {
        if (!found) return
        const restored = createSession(found.token, found.username, found.expiresIn)
        setSession(restored)
        setView(firstView(restored))
        setScreen('app')
      })
      .catch(() => {
        // No session to restore: the app opens on the home screen
      })
      .finally(() => setRestoring(false))
  }, [])

  useEffect(() => {
    if (!session) return
    const timer = setTimeout(renew, Math.max(0, session.expiresAt - Date.now() - RENEW_BEFORE_MS))
    return () => clearTimeout(timer)
  }, [session, renew])

  if (restoring) return null

  const go = (next: Screen) => {
    setExpired(false)
    setScreen(next)
  }

  let content: ReactNode
  if (screen === 'app' && session) {
    const signedOut = () => {
      void signOut()
      setSession(null)
      go('signin')
    }
    // A refused token gets one renewal before the person has to sign in again
    if (view === 'referrals' && referralRole(session.roles)) {
      content = <Referrals session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    } else if (view === 'pending' && canSeePendingList(session.roles)) {
      content = <PendingReferrals session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    } else if (view === 'facilities' && canSeeFacilities(session.roles)) {
      content = <Facilities session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    } else if (view === 'profile' && hasOwnProfile(session)) {
      content = <Profile session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    } else if (view === 'audit' && canSeeAuditTrail(session.roles)) {
      content = <AuditTrail session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    } else {
      content = <Inbox session={session} onNavigate={setView} onExpired={renew} onSignOut={signedOut} />
    }
  } else if (screen === 'signin' || screen === 'app') {
    content = (
      <SignIn
        expired={expired}
        onSignedIn={(created) => {
          setSession(created)
          setView(firstView(created))
          go('app')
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
