const BASE = '/api/human-beings';
const SPECIAL = '/api/special-operations';
const TOKEN_KEY = 'islab.jwt';

let unauthorizedHandler = null;

export function getToken() {
  return localStorage.getItem(TOKEN_KEY);
}

export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = handler;
  return () => {
    if (unauthorizedHandler === handler) unauthorizedHandler = null;
  };
}

async function readBody(res) {
  if (res.status === 204) return null;
  const text = await res.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch (e) {
    return text;
  }
}

export async function apiRequest(url, options = {}, { skipAuthRedirect = false } = {}) {
  const headers = { ...(options.headers || {}) };
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(url, { ...options, headers });
  const body = await readBody(res);
  if (!res.ok) {
    if (res.status === 401) {
      localStorage.removeItem(TOKEN_KEY);
      if (!skipAuthRedirect && unauthorizedHandler) {
        unauthorizedHandler();
      }
    }
    let error;
    if (body && typeof body === 'object') {
      error = { ...body };
    } else {
      error = { message: typeof body === 'string' && body ? body : `Ошибка ${res.status}` };
    }
    error.status = res.status;
    if (!error.message) error.message = `Ошибка ${res.status}`;
    throw error;
  }
  return body;
}

export async function login(username, password) {
  const body = await apiRequest('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  }, { skipAuthRedirect: true });
  if (body && body.token) {
    localStorage.setItem(TOKEN_KEY, body.token);
  }
  return body ? body.user : null;
}

export async function logout() {
  try {
    await apiRequest('/api/auth/logout', { method: 'POST' }, { skipAuthRedirect: true });
  } catch (e) {
  }
  localStorage.removeItem(TOKEN_KEY);
}

export function fetchMe() {
  return apiRequest('/api/auth/me', {}, { skipAuthRedirect: true });
}

export async function fetchHumans({ page, pageSize, sortBy, sortDir, filterName, filterMood, filterWeaponType, filterCarName }) {
  const params = new URLSearchParams({ page, size: pageSize, sortBy, sortDir });
  if (filterName) params.append('filterName', filterName);
  if (filterMood) params.append('filterMood', filterMood);
  if (filterWeaponType) params.append('filterWeaponType', filterWeaponType);
  if (filterCarName) params.append('filterCarName', filterCarName);
  return apiRequest(`${BASE}?${params}`);
}

export function fetchHuman(id) {
  return apiRequest(`${BASE}/${id}`);
}

export function fetchCoordinates() {
  return apiRequest('/api/coordinates');
}

export function fetchCars() {
  return apiRequest('/api/cars');
}

export function fetchEditingStatus(id) {
  return apiRequest(`/api/editing/${id}`);
}

export function createHuman(data) {
  return apiRequest(BASE, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

export function updateHuman(id, data) {
  return apiRequest(`${BASE}/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

export function deleteHuman(id, version) {
  const query = version !== undefined && version !== null ? `?version=${encodeURIComponent(version)}` : '';
  return apiRequest(`${BASE}/${id}${query}`, { method: 'DELETE' });
}

function buildImportFormData(file) {
  const formData = new FormData();
  const uploadFile = file && file.type && file.type.includes('json')
    ? file
    : new File([file], file.name, { type: 'application/json' });
  formData.append('file', uploadFile, file.name);
  return formData;
}

export function previewImportFile(file) {
  return apiRequest('/api/imports/preview', {
    method: 'POST',
    body: buildImportFormData(file),
  });
}

export function importFile(file) {
  return apiRequest('/api/imports', {
    method: 'POST',
    body: buildImportFormData(file),
  });
}

export function fetchImportHistory({ page, pageSize }) {
  const params = new URLSearchParams({ page, size: pageSize });
  return apiRequest(`/api/imports?${params}`);
}

export function fetchImport(id) {
  return apiRequest(`/api/imports/${id}`);
}

export async function downloadImportFile(id, fallbackName) {
  const headers = {};
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`/api/imports/${id}/file`, { headers });
  if (!res.ok) {
    if (res.status === 401) {
      localStorage.removeItem(TOKEN_KEY);
      if (unauthorizedHandler) unauthorizedHandler();
    }
    throw { status: res.status, message: `Не удалось скачать файл (${res.status})` };
  }
  const blob = await res.blob();
  const disposition = res.headers.get('Content-Disposition') || '';
  let fileName = fallbackName || `import-${id}.json`;
  const match = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(disposition);
  if (match) {
    try {
      fileName = decodeURIComponent(match[1].trim().replace(/^"|"$/g, ''));
    } catch (e) {
      fileName = match[1];
    }
  }
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

export function countByImpactSpeedEqual(value) {
  return apiRequest(`${SPECIAL}/count-by-impact-speed-equal?value=${value}`);
}

export function countByImpactSpeedGreater(value) {
  return apiRequest(`${SPECIAL}/count-by-impact-speed-greater?value=${value}`);
}

export function countByWeaponTypeLess(value) {
  return apiRequest(`${SPECIAL}/count-by-weapon-type-less?value=${value}`);
}

export function deleteHeroesWithoutToothpick() {
  return apiRequest(`${SPECIAL}/delete-heroes-without-toothpick`, { method: 'DELETE' });
}

export function previewDeleteToothpick() {
  return apiRequest(`${SPECIAL}/preview-delete-toothpick`);
}

export function transferToLada() {
  return apiRequest(`${SPECIAL}/transfer-heroes-to-lada`, { method: 'POST' });
}

export function previewTransferLada() {
  return apiRequest(`${SPECIAL}/preview-transfer-lada`);
}
