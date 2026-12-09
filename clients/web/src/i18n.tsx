import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'

export type Language = 'en' | 'es'

// The English text is the key. Texts that come from the services are shown as received.
const spanish: Record<string, string> = {
  'Track medical referrals with confidence': 'Seguimiento confiable de derivaciones médicas',
  'Administrative follow-up of traumatology referrals.':
    'Seguimiento administrativo de derivaciones de traumatología.',
  'Sign in': 'Iniciar sesión',
  'Create patient account': 'Crear cuenta de paciente',
  'Secure sign-in': 'Inicio de sesión seguro',
  'Your account is checked against the hospital directory.':
    'Tu cuenta se valida contra el directorio del hospital.',
  'Verified patient accounts': 'Cuentas de paciente verificadas',
  'Patients confirm their email before they can sign in.':
    'Los pacientes confirman su correo antes de iniciar sesión.',
  'Notification inbox': 'Bandeja de notificaciones',
  'Your notices in one place, newest first.': 'Tus avisos en un solo lugar, los más recientes primero.',
  'Academic project - synthetic data only': 'Proyecto académico - solo datos sintéticos',
  'Welcome back. Enter your credentials.': 'Bienvenido de nuevo. Ingresa tus credenciales.',
  'Register as a patient to access MediTrack.': 'Regístrate como paciente para acceder a MediTrack.',
  Username: 'Usuario',
  'Given name': 'Nombre',
  Surname: 'Apellido',
  'Use letters, spaces, apostrophes or hyphens only': 'Usa solo letras, espacios, apóstrofos o guiones',
  Menu: 'Menú',
  'Close menu': 'Cerrar menú',
  Close: 'Cerrar',
  'Main navigation': 'Navegación principal',
  '{count} unread': '{count} sin leer',
  'All read': 'Todo leído',
  Notifications: 'Notificaciones',
  Password: 'Contraseña',
  Show: 'Mostrar',
  Hide: 'Ocultar',
  'Show password': 'Mostrar contraseña',
  'Hide password': 'Ocultar contraseña',
  'This field is required': 'Este campo es obligatorio',
  'New patient? Create an account': '¿Primera vez como paciente? Crea una cuenta',
  'If you just registered, open the link in your email first.':
    'Si acabas de registrarte, primero abre el enlace que llegó a tu correo.',
  'Invalid credentials': 'Credenciales incorrectas',
  'The service is temporarily unavailable. Please try again in a few minutes.':
    'El servicio no está disponible por el momento. Inténtalo en unos minutos.',
  "We can't reach MediTrack. Check your connection and try again.":
    'No podemos conectar con MediTrack. Revisa tu conexión e inténtalo de nuevo.',
  'Your session expired. Sign in again.': 'Tu sesión expiró. Inicia sesión de nuevo.',
  'Signing in...': 'Iniciando sesión...',
  Email: 'Correo electrónico',
  'Confirm password': 'Confirmar contraseña',
  "3 to 20 characters: letters, digits, '.', '_' or '-', starting with a letter. Saved in lowercase.":
    "De 3 a 20 caracteres: letras, números, '.', '_' o '-', comenzando con una letra. Se guarda en minúsculas.",
  'Password requirements': 'Requisitos de la contraseña',
  '8 to 128 characters': 'De 8 a 128 caracteres',
  'At least three of: uppercase, lowercase, number, symbol':
    'Al menos tres de: mayúscula, minúscula, número, símbolo',
  'Does not contain your username': 'No contiene tu nombre de usuario',
  'Create account': 'Crear cuenta',
  'Creating account...': 'Creando cuenta...',
  'Already have an account? Sign in': '¿Ya tienes cuenta? Inicia sesión',
  'The username does not have the required format': 'El usuario no tiene el formato requerido',
  'Enter a valid email address': 'Ingresa un correo válido',
  'Passwords do not match': 'Las contraseñas no coinciden',
  'Username not available': 'Nombre de usuario no disponible',
  'The password does not meet the password policy':
    'La contraseña no cumple la política de contraseñas',
  'Check your email': 'Revisa tu correo',
  'We sent a verification link to {email}. It works once and expires in 24 hours.':
    'Enviamos un enlace de verificación a {email}. Funciona una sola vez y caduca en 24 horas.',
  'Go to sign in': 'Ir a iniciar sesión',
  Inbox: 'Bandeja de entrada',
  'Sign out': 'Cerrar sesión',
  'Sign out?': '¿Cerrar sesión?',
  'You will need to sign in again.': 'Tendrás que iniciar sesión de nuevo.',
  Cancel: 'Cancelar',
  Back: 'Volver',
  'Load more': 'Cargar más',
  'Loading...': 'Cargando...',
  'You have no notifications yet': 'Aún no tienes notificaciones',
  'We could not load your notifications.': 'No pudimos cargar tus notificaciones.',
  'Try again': 'Reintentar',
  'Select a notification': 'Selecciona una notificación',
  'Choose an item from your inbox to read its full message.':
    'Elige un elemento de tu bandeja para leer el mensaje completo.',
  Unread: 'No leída',
  Language: 'Idioma',
  PATIENT: 'Paciente',
  ORIGINATING_PHYSICIAN: 'Médico de origen',
  ORIGINATING_COORDINATOR: 'Coordinador de origen',
  RECEIVING_COORDINATOR: 'Coordinador receptor',
  SUPERVISOR: 'Supervisor',
  ADMIN: 'Administrador',
}

const english: Record<string, string> = {
  PATIENT: 'Patient',
  ORIGINATING_PHYSICIAN: 'Originating physician',
  ORIGINATING_COORDINATOR: 'Originating coordinator',
  RECEIVING_COORDINATOR: 'Receiving coordinator',
  SUPERVISOR: 'Supervisor',
  ADMIN: 'Administrator',
}

type Translate = (text: string, values?: Record<string, string>) => string

interface LanguageContext {
  language: Language
  setLanguage: (language: Language) => void
  t: Translate
}

const Context = createContext<LanguageContext | null>(null)
const STORAGE_KEY = 'meditrack.language'

function savedLanguage(): Language {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'es' ? 'es' : 'en'
  } catch {
    return 'en'
  }
}

export function LanguageProvider({ children, initial }: { children: ReactNode; initial?: Language }) {
  const [language, setLanguage] = useState<Language>(initial ?? savedLanguage)

  useEffect(() => {
    document.documentElement.lang = language
    try {
      localStorage.setItem(STORAGE_KEY, language)
    } catch {
      // The choice only lasts for this visit
    }
  }, [language])

  const t: Translate = (text, values) => {
    let result = (language === 'es' ? spanish[text] : english[text]) ?? text
    for (const [name, value] of Object.entries(values ?? {})) result = result.replace(`{${name}}`, value)
    return result
  }

  return <Context.Provider value={{ language, setLanguage, t }}>{children}</Context.Provider>
}

// oxlint-disable-next-line react/only-export-components
export function useLanguage() {
  const context = useContext(Context)
  if (!context) throw new Error('useLanguage needs a LanguageProvider')
  return context
}
