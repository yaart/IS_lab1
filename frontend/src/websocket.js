import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';

let client = null;

const CLIENT_ID = (typeof crypto !== 'undefined' && crypto.randomUUID)
  ? crypto.randomUUID()
  : 'c-' + Math.random().toString(36).slice(2) + Date.now().toString(36);

let listeners = [];
let editingListeners = [];
let specialListeners = [];
let sendQueue = [];

export function getClientId() {
  return CLIENT_ID;
}

export function connect(onConnected) {
  if (client && client.active) {
    if (onConnected && client.connected) onConnected(true);
    return;
  }
  client = new Client({
    webSocketFactory: () => new SockJS(`/ws`),
    reconnectDelay: 5000,
    onConnect: () => {
      client.subscribe('/topic/entities', (msg) => {
        try {
          const event = JSON.parse(msg.body);
          listeners.forEach(fn => fn(event));
        } catch (e) {
          listeners.forEach(fn => fn());
        }
      });
      client.subscribe('/topic/editing', (msg) => {
        try {
          const event = JSON.parse(msg.body);
          editingListeners.forEach(fn => fn(event));
        } catch (e) {}
      });
      client.subscribe('/topic/special-operations', (msg) => {
        try {
          const event = JSON.parse(msg.body);
          specialListeners.forEach(fn => fn(event));
        } catch (e) {}
      });
      sendQueue.forEach(m => client.publish(m));
      sendQueue = [];
      if (onConnected) onConnected(true);
    },
    onDisconnect: () => { if (onConnected) onConnected(false); },
  });
  client.activate();
}

export function disconnect() {
  if (client) {
    try { client.deactivate(); } catch (e) {}
    client = null;
  }
  sendQueue = [];
}

export function sendEditingStatus(id, editing) {
  const msg = {
    destination: '/app/editing',
    body: JSON.stringify({ id, clientId: CLIENT_ID, editing }),
  };
  if (client && client.connected) {
    client.publish(msg);
  } else {
    sendQueue.push(msg);
  }
}

export function onChange(fn) {
  listeners.push(fn);
  return () => { listeners = listeners.filter(f => f !== fn); };
}

export function onEditingChange(fn) {
  editingListeners.push(fn);
  return () => { editingListeners = editingListeners.filter(f => f !== fn); };
}

export function onSpecialOperation(fn) {
  specialListeners.push(fn);
  return () => { specialListeners = specialListeners.filter(f => f !== fn); };
}
