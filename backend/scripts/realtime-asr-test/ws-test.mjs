import { Client } from '@stomp/stompjs';
import { WebSocket } from 'ws';

const TOKEN = process.argv[2] || '';
const wsUrl = 'ws://localhost:8080/api/v1/ws/transcribe';
console.log('Connecting to:', wsUrl);

const factory = () => new WebSocket(wsUrl, 'v12.stomp');

const client = new Client({
  webSocketFactory: factory,
  connectHeaders: TOKEN ? { Authorization: `Bearer ${TOKEN}` } : {},
  onConnect: () => { console.log('✅ CONNECTED'); client.deactivate(); },
  onStompError: (frame) => console.log('❌ STOMP ERR:', frame.headers.message),
  onWebSocketError: (event) => console.log('❌ WS ERR:', JSON.stringify(event)),
  onDisconnect: (frame) => console.log('DISCONN:', JSON.stringify(frame)),
  debug: (str) => console.log('  DEBUG:', str.slice(0, 120)),
});

client.activate();
setTimeout(() => {
  if (!client.connected) { console.log('❌ Timeout waiting for connection'); }
  client.deactivate();
  process.exit(0);
}, 8000);
