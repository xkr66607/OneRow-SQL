import { test } from 'node:test'
import assert from 'node:assert/strict'
import { studyServiceAddress, serviceAddress } from '../src/studio-client.ts'

test('registration accepts the exact printed URL without broadening RPC endpoints', () => {
  for (const root of ['https://learn.example.org', 'https://campus.example.org:9487', 'http://127.0.0.1:8789']) {
    for (const suffix of ['', '/', '/#/studio'])
      assert.equal(studyServiceAddress(' ' + root + suffix + ' '), root)
    assert.throws(() => serviceAddress(root + '/#/studio'))
  }
})

test('a link to sign in never carries credentials, invitations, arbitrary paths or query strings', () => {
  for (const value of ['http://campus.example.org', 'https://account:pass@campus.example.org',
    'https://campus.example.org/?invite=x', 'https://campus.example.org/#/studio/room',
    'https://campus.example.org/path/#/studio', 'http://127.1', 'https://campus.example.org:0',
    'https://campus.example.org:66000', 'https://campus.example.org//', 'https://campus.example.org/#/studio?x',
    'https://campus.example.org:/#/studio', 'https://learn.example.org/../', 'not a link'])
    assert.equal(studyServiceAddress(value), '', value)
})
