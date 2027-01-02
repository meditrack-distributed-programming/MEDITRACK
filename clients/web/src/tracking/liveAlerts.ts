import type { MqttClient } from 'mqtt'
import { liveAlertsUrl } from '../config'

/** A live deadline alert of MS-05: ids and times only, no patient data. */
export interface LiveAlert {
  referralId: string
  /** SUBMITTED waited too long for the receipt, RECEIVED for the review */
  stage: 'SUBMITTED' | 'RECEIVED'
  deadline: string
  hoursOverdue: number
}

/** False where the web client has no live channel (behind API Gateway): the list still works. */
export const liveAlertsAvailable = liveAlertsUrl !== null

/** The live channel of a facility; RabbitMQ lets only its receiving coordinators read it. */
export const alertTopic = (facilityId: string) => `meditrack/deadlines/escalations/${facilityId}`

/** Reads one message of the channel; anything that is not an alert is ignored. */
export function parseAlert(payload: string): LiveAlert | null {
  try {
    const message = JSON.parse(payload) as Record<string, unknown>
    const stage = message.stage
    if (typeof message.referral_id !== 'string' || (stage !== 'SUBMITTED' && stage !== 'RECEIVED')) return null
    return {
      referralId: message.referral_id,
      stage,
      deadline: String(message.deadline ?? ''),
      hoursOverdue: Number(message.hours_overdue ?? 0),
    }
  } catch {
    return null
  }
}

/**
 * Listens to the live alerts of the facility of the coordinator: MQTT over WebSocket to RabbitMQ,
 * with the facility as the user name and the token as the password (RabbitMQ asks MS-05 whether to
 * let them in). It reconnects by itself; a renewed token means a new connection. The MQTT library is
 * downloaded only when this screen opens. Returns the function that stops listening.
 */
export function watchLiveAlerts(
  facilityId: string,
  token: string,
  onAlert: (alert: LiveAlert) => void,
  onLive: (live: boolean) => void,
): () => void {
  const url = liveAlertsUrl
  if (url === null) return () => {}
  let client: MqttClient | null = null
  let stopped = false
  import('mqtt')
    .then(({ default: mqtt }) => {
      if (stopped) return
      const connection = mqtt.connect(url, {
        username: facilityId,
        password: token,
        // MS-05 accepts only client ids that start with the facility and a dot
        clientId: `${facilityId}.${Math.random().toString(36).slice(2, 12)}`,
        clean: true,
        // A ping every 30 seconds: RabbitMQ closes a WebSocket that sends nothing for 60 seconds,
        // and an alert published while the client reconnects would be lost
        keepalive: 30,
        connectTimeout: 5_000,
        reconnectPeriod: 5_000,
      })
      connection.on('connect', () => {
        connection.subscribe(alertTopic(facilityId), { qos: 1 }, (error, granted) => {
          // A refused subscription comes back with the code 128
          onLive(!error && (granted ?? []).every((grant) => grant.qos < 128))
        })
      })
      connection.on('message', (_topic, payload) => {
        const alert = parseAlert(payload.toString())
        if (alert) onAlert(alert)
      })
      // Without a connection the list still works; the screen says the alerts are off
      connection.on('close', () => onLive(false))
      connection.on('error', () => onLive(false))
      client = connection
    })
    .catch(() => onLive(false))
  return () => {
    stopped = true
    client?.end(true)
  }
}
