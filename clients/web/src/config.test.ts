import { describe, expect, it } from 'vitest'
import { liveAlertsAddress } from './config'

// Where the web client listens to the live deadline alerts of MS-05 (MQTT over WebSocket)
describe('liveAlertsAddress', () => {
  it('uses the Web MQTT port of RabbitMQ in the local environment', () => {
    expect(liveAlertsAddress(undefined, undefined, 'http://localhost:5173')).toBe('ws://localhost:15675/ws')
  })

  it('uses /mqtt of the same address behind the nginx of the web image', () => {
    expect(liveAlertsAddress('', undefined, 'https://web.example')).toBe('wss://web.example/mqtt')
  })

  it('has no live channel behind API Gateway unless an address is given', () => {
    const gateway = 'https://abc123.execute-api.us-east-1.amazonaws.com'
    expect(liveAlertsAddress(gateway, undefined, 'http://site.example')).toBeNull()
    expect(liveAlertsAddress(gateway, 'wss://broker.example/ws', 'http://site.example')).toBe('wss://broker.example/ws')
  })
})
