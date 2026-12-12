#!/usr/bin/env node
/**
 * Realtime ASR E2E Test Script
 *
 * Prerequisites:
 *   npm install
 *
 * Environment variables:
 *   API_BASE      - Backend base URL (default: http://localhost:8080/api/v1)
 *   ACCESS_TOKEN  - Valid access token for authentication
 *   PROJECT_ID    - Project ID to use for test
 *   AUDIO_FILE    - Path to WAV file (16kHz, mono, PCM) (default: ./test-audio.wav)
 *   CHUNK_MS      - Audio chunk duration in milliseconds (default: 100)
 *
 * Usage:
 *   node realtime-asr-test.mjs
 *   ACCESS_TOKEN=xxx PROJECT_ID=proj_xxx node realtime-asr-test.mjs
 */

import { Client } from '@stomp/stompjs';
import { WebSocket } from 'ws';
import { readFileSync } from 'fs';

const API_BASE = process.env.API_BASE || 'http://localhost:8080/api/v1';
const ACCESS_TOKEN = process.env.ACCESS_TOKEN || '';
const PROJECT_ID = process.env.PROJECT_ID || '';
const AUDIO_FILE = process.env.AUDIO_FILE || './test-audio.wav';
const AUDIO_STREAM_FORMAT = (process.env.AUDIO_STREAM_FORMAT || 'wav').toLowerCase();
// Aliyun Fun-ASR realtime docs recommend sending about 100ms audio frames.
const CHUNK_MS = parseInt(process.env.CHUNK_MS || '100', 10);
const STREAM_DELAY_MS = parseInt(process.env.STREAM_DELAY_MS || String(CHUNK_MS), 10);

// WebSocket base is API_BASE with ws/wss scheme
const WS_BASE = API_BASE.replace(/^http/, 'ws');

let stompClient = null;
let sessionId = null;
let wsUrl = null;
let resultDestination = null;
let sessionStatus = null;
let transcriptSegments = [];
let errors = [];
let updateCount = 0;
let audioChunksSent = 0;

function log(level, msg) {
  const ts = new Date().toISOString().slice(11, 23);
  console.log(`[${ts}] [${level}] ${msg}`);
}

function info(msg) { log('INFO', msg); }
function warn(msg) { log('WARN', msg); }
function error(msg) { log('ERROR', msg); }

async function apiRequest(method, path, body = null) {
  const url = `${API_BASE}${path}`;
  const headers = { 'Content-Type': 'application/json' };
  if (ACCESS_TOKEN) {
    headers['Authorization'] = `Bearer ${ACCESS_TOKEN}`;
  }

  const opts = { method, headers };
  if (body) {
    opts.body = JSON.stringify(body);
  }

  const res = await fetch(url, opts);
  const text = await res.text();
  let data = null;
  try { data = JSON.parse(text); } catch { data = text; }

  if (!res.ok) {
    throw new Error(`HTTP ${res.status}: ${text}`);
  }
  return data;
}

async function createRealtimeSession(audioInfo) {
  info(`Creating realtime session via POST /projects/${PROJECT_ID}/transcription-sessions/realtime`);

  const body = {
    title: 'E2E-Test-Realtime',
    sourceMaterialId: null,
    parseJobId: null,
    language: 'zh',
    enableTimestamps: true,
    enablePunctuation: true,
    enableVad: true,
    hotWords: null,
    audioFormat: AUDIO_STREAM_FORMAT.toUpperCase(),
    sampleRate: audioInfo.sampleRate
  };

  const res = await apiRequest('POST', `/projects/${PROJECT_ID}/transcription-sessions/realtime`, body);
  const vo = res.data || res;

  sessionId = vo.sessionId;
  wsUrl = vo.wsUrl;
  resultDestination = vo.resultDestination;
  sessionStatus = vo.status;

  info(`Session created: sessionId=${sessionId}, status=${sessionStatus}, wsUrl=${wsUrl}`);
  info(`  ackDestination: ${vo.ackDestination}`);
  info(`  resultDestination: ${resultDestination}`);

  return vo;
}

async function connectWebSocket() {
  return new Promise((resolve, reject) => {
    // Build WebSocket URL - wsUrl from server is like "/ws/transcribe"
    // WS_BASE = ws://host/api/v1, wsUrl = /ws/transcribe -> ws://host/api/v1/ws/transcribe
    let wsEndpoint;
    if (wsUrl && wsUrl.startsWith('/')) {
      // Relative path - prepend WS_BASE (which already includes context path)
      wsEndpoint = WS_BASE + wsUrl;
    } else if (wsUrl && wsUrl.startsWith('ws')) {
      wsEndpoint = wsUrl;
    } else {
      wsEndpoint = WS_BASE + '/ws/transcribe';
    }

    info(`Connecting STOMP to ${wsEndpoint}`);

    let connectionReady = false;
    stompClient = new Client({
      webSocketFactory: () => new WebSocket(wsEndpoint, 'v12.stomp'),
      connectHeaders: ACCESS_TOKEN ? { Authorization: `Bearer ${ACCESS_TOKEN}` } : {},
      heartbeatFrequency: 0,
      reconnectDelay: 0,  // Disable auto-reconnect; we handle reconnection manually
      onStompError: (frame) => {
        error(`STOMP ERROR: ${frame.headers.message || 'unknown'}`);
      },
      onWebSocketError: (event) => {
        error(`WebSocket error: ${JSON.stringify(event)}`);
      },
      onDisconnect: (frame) => {
        connectionReady = false;
        warn('STOMP disconnected');
      },
      onWebSocketClose: (event) => {
        warn(`WebSocket closed: code=${event.code} reason=${event.reason || 'none'}`);
      },
      debug: (str) => { /* suppress STOMP protocol noise */ }
    });

    stompClient.onConnect = ((frame) => {
      info('STOMP connected');
      connectionReady = true;

      // Subscribe to ack destination (user-specific queue)
      const ackDest = '/user/queue/transcribe/acks';
      info(`Subscribing to ${ackDest}`);
      stompClient.subscribe(ackDest, (message) => {
        const body = JSON.parse(message.body);
        info(`[ACK] sessionId=${body.sessionId}, status=${body.status}`);
      });

      // Subscribe to errors
      info('Subscribing to /queue/transcribe/errors');
      stompClient.subscribe('/queue/transcribe/errors', (message) => {
        const body = JSON.parse(message.body);
        warn(`[ERROR] ${JSON.stringify(body)}`);
        errors.push(body);
      });

      // Subscribe to transcription results (session-specific topic)
      const resultDest = resultDestination || `/topic/transcription-sessions/${sessionId}`;
      info(`Subscribing to ${resultDest}`);
      stompClient.subscribe(resultDest, (message) => {
        updateCount++;
        const body = JSON.parse(message.body);
        info(`[UPDATE #${updateCount}] sessionId=${body.sessionId}, status=${body.status}, msg=${body.message}`);
        if (body.segments && body.segments.length > 0) {
          for (const seg of body.segments) {
            info(`  Segment: seq=${seg.sequenceNo}, text="${seg.text}", isFinal=${seg.isFinal}, startMs=${seg.startMs}, endMs=${seg.endMs}`);
            transcriptSegments.push(seg);
          }
        }
        if (body.resultSummary) {
          info(`  Summary: segments=${body.resultSummary.segmentCount}, chars=${body.resultSummary.characterCount}`);
        }
        sessionStatus = body.status;
      });

      resolve();
    });

    stompClient.activate();
  });
}

async function readWavAudio() {
  const fs = await import('fs');

  if (!fs.existsSync(AUDIO_FILE)) {
    throw new Error(`Audio file not found: ${AUDIO_FILE}`);
  }

  const buffer = readFileSync(AUDIO_FILE);
  info(`Audio file read: ${AUDIO_FILE}, size=${buffer.length} bytes`);

  if (buffer.length < 44) {
    throw new Error('WAV file too small');
  }

  const riff = buffer.slice(0, 4).toString('ascii');
  if (riff !== 'RIFF') {
    throw new Error(`Not a valid WAV file: RIFF header=${riff}`);
  }

  const wave = buffer.slice(8, 12).toString('ascii');
  if (wave !== 'WAVE') {
    throw new Error(`Not a valid WAV file: WAVE header=${wave}`);
  }

  const channels = buffer.readUInt16LE(22);
  const sampleRate = buffer.readUInt32LE(24);
  const bitsPerSample = buffer.readUInt16LE(34);

  info(`WAV: channels=${channels}, sampleRate=${sampleRate}, bitsPerSample=${bitsPerSample}`);

  let dataOffset = 12;
  while (dataOffset < buffer.length - 8) {
    const chunkId = buffer.slice(dataOffset, dataOffset + 4).toString('ascii');
    const chunkSize = buffer.readUInt32LE(dataOffset + 4);
    if (chunkId === 'data') {
      break;
    }
    dataOffset += 8 + chunkSize;
  }

  const audioData = buffer.slice(dataOffset + 8);
  info(`Audio data size: ${audioData.length} bytes`);

  const bytesPerSample = bitsPerSample / 8;
  const frameSize = channels * bytesPerSample;
  const chunkBytes = Math.floor(sampleRate * (CHUNK_MS / 1000) * frameSize);
  const payload = AUDIO_STREAM_FORMAT === 'wav' ? buffer : audioData;

  const chunks = [];
  for (let offset = 0; offset < payload.length; offset += chunkBytes) {
    chunks.push(payload.slice(offset, offset + chunkBytes));
  }

  info(`Audio stream format: ${AUDIO_STREAM_FORMAT}, payloadSize=${payload.length} bytes`);
  info(`Split into ${chunks.length} chunks of ~${chunkBytes} bytes (${CHUNK_MS}ms each)`);
  return { chunks, audioData, sampleRate, channels, bitsPerSample, payloadSize: payload.length };
}

async function sendStart() {
  info(`Sending /app/transcribe/start for session ${sessionId}`);

  // Wait for connection to be ready
  const connected = await waitForConnection();
  if (!connected) {
    warn('STOMP not connected for start, proceeding...');
    return;
  }

  // Publish START message. The server sends an ACK to /user/queue/transcribe/acks
  // which the onConnect handler is already subscribed to. We don't need STOMP RECEIPT
  // since RECEIPT is unreliable for /app destinations.
  stompClient.publish({
    destination: '/app/transcribe/start',
    body: JSON.stringify({
      sessionId: sessionId,
      projectId: PROJECT_ID,
      title: 'E2E-Test-Realtime',
      language: 'zh',
      enableTimestamps: true,
      enablePunctuation: true,
      enableVad: true,
      hotWords: null,
      audioFormat: AUDIO_STREAM_FORMAT.toUpperCase()
    })
  });

  // Give the broker a brief moment to deliver the ACK subscription result.
  await new Promise(r => setTimeout(r, 300));
  info('START published, waiting for ACK...');
}

async function sendAudioChunks(chunks) {
  // Keep audio streaming close to realtime; long gaps trigger provider-side timeout.
  await new Promise(r => setTimeout(r, Math.min(STREAM_DELAY_MS, 300)));

  for (let i = 0; i < chunks.length; i++) {
    const chunk = chunks[i];
    audioChunksSent++;
    const base64 = Buffer.from(chunk).toString('base64');

    if (audioChunksSent <= 3 || audioChunksSent >= chunks.length) {
      info(`Sending audio chunk #${audioChunksSent}/${chunks.length} (${chunk.length} bytes)`);
    } else if (audioChunksSent === 4) {
      info(`... sending remaining ${chunks.length - 3} chunks ...`);
    }

    // Ensure we have a stable STOMP connection before each chunk
    const connected = await waitForConnection(8000);
    if (!connected) {
      warn(`STOMP not connected before chunk #${audioChunksSent}, retrying once...`);
      await new Promise(r => setTimeout(r, 2000));
    }

    // Retry logic for transient STOMP connection issues
    const maxRetries = 3;
    let lastError = null;
    for (let retry = 0; retry < maxRetries; retry++) {
      try {
        if (!stompClient || !stompClient.connected) {
          throw new Error('STOMP not connected');
        }

        stompClient.publish({
          destination: '/app/transcribe/audio',
          body: JSON.stringify({
            sessionId: sessionId,
            audioBase64: base64
          })
        });
        lastError = null;
        break;
      } catch (err) {
        lastError = err;
        warn(`Chunk #${audioChunksSent} publish failed (retry ${retry + 1}/${maxRetries}): ${err.message}`);
        await new Promise(r => setTimeout(r, Math.max(100, Math.min(STREAM_DELAY_MS, 300))));
      }
    }

    if (lastError) {
      warn(`Chunk #${audioChunksSent} failed after retries, continuing...`);
    }

    await new Promise(r => setTimeout(r, Math.max(20, STREAM_DELAY_MS)));
  }
}

async function waitForConnection(maxWaitMs = 5000) {
  const start = Date.now();
  while (!stompClient || !stompClient.connected) {
    if (Date.now() - start > maxWaitMs) {
      return false;
    }
    await new Promise(r => setTimeout(r, 500));
  }
  return true;
}

async function sendStop() {
  info(`Sending /app/transcribe/stop for session ${sessionId}`);

  const connected = await waitForConnection();
  if (!connected) {
    warn('STOMP not connected for stop, proceeding anyway');
    await new Promise(r => setTimeout(r, 3000));
    return;
  }

  const maxRetries = 3;
  let lastError = null;
  for (let retry = 0; retry < maxRetries; retry++) {
    try {
      stompClient.publish({
        destination: '/app/transcribe/stop',
        body: JSON.stringify({ sessionId: sessionId })
      });
      lastError = null;
      break;
    } catch (err) {
      lastError = err;
      warn(`STOP publish failed (retry ${retry + 1}/${maxRetries}): ${err.message}`);
      await new Promise(r => setTimeout(r, 1000));
    }
  }

  if (lastError) {
    warn(`STOP failed after ${maxRetries} retries: ${lastError.message}`);
  }

  await new Promise(r => setTimeout(r, 3000));
}

async function checkSessionStatus() {
  try {
    const res = await apiRequest('GET', `/transcription-sessions/${sessionId}`);
    const vo = res.data || res;
    info(`Session status check: ${vo.status}, segments=${vo.segmentCount || 0}, chars=${vo.characterCount || 0}`);
    return vo;
  } catch (e) {
    error(`Failed to check session status: ${e.message}`);
    return null;
  }
}

async function checkSegments() {
  try {
    const res = await apiRequest('GET', `/transcription-sessions/${sessionId}/segments?page=1&pageSize=100`);
    const vo = res.data || res;
    const items = vo.items || vo.list || vo || [];
    const arr = Array.isArray(items) ? items : [];
    info(`Session segments from DB: ${arr.length} segments`);
    for (const seg of arr) {
      info(`  DB: seq=${seg.sequenceNo}, text="${seg.text}", isFinal=${seg.isFinal}`);
    }
    return arr;
  } catch (e) {
    error(`Failed to check segments: ${e.message}`);
    return [];
  }
}

function disconnect() {
  if (stompClient) {
    stompClient.deactivate();
    info('STOMP client deactivated');
  }
}

async function cleanup() {
  try {
    await apiRequest('DELETE', `/transcription-sessions/${sessionId}`);
    info(`Session ${sessionId} closed via DELETE`);
  } catch (e) {
    warn(`Failed to delete session: ${e.message}`);
  }
}

async function main() {
  console.log('='.repeat(60));
  info('Realtime ASR E2E Test Starting');
  info(`API_BASE: ${API_BASE}`);
  info(`PROJECT_ID: ${PROJECT_ID || '(required)'}`);
  info(`AUDIO_FILE: ${AUDIO_FILE}`);
  info(`AUDIO_STREAM_FORMAT: ${AUDIO_STREAM_FORMAT}`);
  info(`CHUNK_MS: ${CHUNK_MS}`);
  info(`ACCESS_TOKEN: ${ACCESS_TOKEN ? '****' + ACCESS_TOKEN.slice(-6) : '(not set)'}`);
  console.log('='.repeat(60));

  if (!PROJECT_ID) {
    error('PROJECT_ID environment variable is required');
    process.exit(1);
  }

  if (!ACCESS_TOKEN) {
    warn('ACCESS_TOKEN not set - WebSocket auth may fail');
  }

  try {
    if (AUDIO_STREAM_FORMAT !== 'wav' && AUDIO_STREAM_FORMAT !== 'pcm') {
      throw new Error(`AUDIO_STREAM_FORMAT must be wav or pcm, got: ${AUDIO_STREAM_FORMAT}`);
    }

    // Step 1: Read audio
    info('\n--- Step 1: Read Audio File ---');
    const audioInfo = await readWavAudio();

    // Step 2: Create session via REST
    info('\n--- Step 2: Create Realtime Session ---');
    await createRealtimeSession(audioInfo);

    // Step 3: Connect STOMP WebSocket
    info('\n--- Step 3: Connect STOMP WebSocket ---');
    await connectWebSocket();

    const { chunks } = audioInfo;

    // Step 4: Send START
    info('\n--- Step 4: Send START ---');
    await sendStart();

    // Step 5: Send audio chunks
    info('\n--- Step 5: Send Audio Chunks ---');
    await sendAudioChunks(chunks);

    // Step 6: Send STOP
    info('\n--- Step 6: Send STOP ---');
    await sendStop();

    // Step 7: Wait for final updates
    info('\n--- Step 7: Wait for Final Updates ---');
    await new Promise(r => setTimeout(r, 2000));

    // Step 8: Check session status
    info('\n--- Step 8: Check Session Status via REST ---');
    const finalStatus = await checkSessionStatus();

    // Step 9: Check segments in DB
    info('\n--- Step 9: Check Transcript Segments in DB ---');
    const dbSegments = await checkSegments();

    // Cleanup
    info('\n--- Cleanup ---');
    disconnect();
    await cleanup();

    // Summary
    console.log('\n' + '='.repeat(60));
    info('TEST SUMMARY');
    console.log('='.repeat(60));
    info(`Session ID:     ${sessionId}`);
    info(`Final Status:   ${sessionStatus} (DB: ${finalStatus?.status})`);
    info(`WS Updates:     ${updateCount}`);
    info(`Segments (WS):  ${transcriptSegments.length}`);
    info(`Segments (DB):  ${dbSegments.length}`);
    info(`Audio Chunks:   ${audioChunksSent}`);
    info(`Errors:         ${errors.length}`);
    if (errors.length > 0) {
      for (const err of errors) {
        error(`  ${JSON.stringify(err)}`);
      }
    }

    const passed = sessionStatus === 'COMPLETED' && dbSegments.length > 0;
    console.log('='.repeat(60));
    info(passed ? '✅ TEST PASSED' : '⚠️  TEST COMPLETED (see above for issues)');
    console.log('='.repeat(60));

    process.exit(passed ? 0 : 1);
  } catch (e) {
    error(`\nTest failed with exception: ${e.message}`);
    error(e.stack);
    disconnect();
    process.exit(1);
  }
}

main();
