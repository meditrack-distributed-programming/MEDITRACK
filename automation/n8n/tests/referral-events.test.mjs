// Unit tests of the code of the workflow referral-events: the same JavaScript that n8n runs, read
// from the exported workflow, with the inputs n8n would give it.
// Run from the repository root: node --test "automation/n8n/tests/*.test.mjs"
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'

const workflow = JSON.parse(readFileSync(new URL('../workflows/referral-events.json', import.meta.url), 'utf8'))
const codeOf = (name) => workflow.nodes.find((node) => node.name === name).parameters.jsCode

/** Runs "Choose the notice" with the events of one Kafka message, as the Kafka trigger gives them. */
function chooseNotices(...events) {
  const run = new Function('$input', codeOf('Choose the notice'))
  return run({ all: () => events.map((event) => ({ json: event })) }).map((item) => item.json)
}

/** Runs "Build the delivery job" for one chosen notice, with the facility name of MS-02. */
function buildJob(notice, facilityName) {
  const run = new Function('$', '$json', codeOf('Build the delivery job'))
  return run(() => ({ item: { json: notice } }), { name: facilityName }).json
}

/** A DeadlineExceeded of MS-05, as in services/ms05-tracking/events/deadline-exceeded.schema.json */
function deadlineExceeded(stage, overrides = {}) {
  return {
    event_id: '5b0c6f7e-1a2b-4c3d-8e9f-0a1b2c3d4e5f',
    event_type: 'DeadlineExceeded',
    aggregate_id: 'ca4b1ba8-fab0-44b5-a4dc-66770f3b1759',
    version: 1,
    timestamp_utc: '2027-01-02T04:07:33Z',
    correlation_id: 'test',
    schema_version: '1',
    payload: {
      referral_id: 'ca4b1ba8-fab0-44b5-a4dc-66770f3b1759',
      version: 1,
      stage,
      waiting_since: '2026-12-30T04:00:00Z',
      deadline: '2027-01-02T04:00:00Z',
      hours_overdue: 3,
      origin_facility_id: 'center-a',
      destination_facility_id: 'hospital-b',
      physician_subject: 'sub-physician',
      ...overrides,
    },
  }
}

test('a referral not received in time gives one receipt notice to its physician, keyed by the alert', () => {
  const alert = deadlineExceeded('SUBMITTED')

  const notices = chooseNotices(alert)

  assert.equal(notices.length, 1)
  assert.equal(notices[0].notice_type, 'RECEIPT_OVERDUE')
  assert.equal(notices[0].recipient_id, 'sub-physician')
  // The Idempotency-Key of MS-06 is event_id:recipient_id:notice_type; MS-05 sends a repeated alert
  // with the same event id, so a second delivery of it creates no second notice
  assert.deepEqual(chooseNotices(alert), notices)
  const job = buildJob(notices[0], 'Hospital B')
  assert.equal(job.event_id, alert.event_id)
  assert.equal(job.title, 'Referral not received in time')
  assert.match(job.message, /^Hospital B has not received your referral ca4b1ba8; the deadline passed 3 hours ago\.$/)
})

test('a referral received but not reviewed in time gives the review notice, without clinical data', () => {
  const [notice] = chooseNotices(deadlineExceeded('RECEIVED', { hours_overdue: 0 }))

  assert.equal(notice.notice_type, 'REVIEW_OVERDUE')
  const job = buildJob(notice, undefined)
  assert.equal(job.title, 'Referral not reviewed in time')
  // Without the name of MS-02 the facility id is used; the alert never carries patient data
  assert.equal(job.message,
    'hospital-b received your referral ca4b1ba8 but has not accepted or returned it; the deadline has just passed.')
  assert.deepEqual(Object.keys(job).sort(), ['event_id', 'message', 'notice_type', 'recipient_id', 'title'])
})

test('an alert without a known physician, and an event that is not for the physician, give no notice', () => {
  const submitted = { ...deadlineExceeded('SUBMITTED'), event_type: 'ReferralSubmitted' }

  assert.deepEqual(chooseNotices(deadlineExceeded('SUBMITTED', { physician_subject: null }), submitted), [])
})
