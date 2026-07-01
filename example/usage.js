'use strict';

var accessToken = null;
var secureStorage = cordova.plugins.SecureStorageRTVN;

async function login(username, password) {
  var response = await fetch(API_URL + '/api/login', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      username: username,
      password: password
    })
  });

  if (!response.ok) {
    throw new Error('Login failed');
  }

  var data = await response.json();
  accessToken = data.accessToken;
  await secureStorage.set('refresh_token', data.refreshToken);
}

async function restoreSession() {
  var refreshToken;
  try {
    refreshToken = await secureStorage.get('refresh_token');
  } catch (error) {
    if (error !== 'NOT_FOUND') {
      await secureStorage.clear();
    }
    throw error;
  }

  var response = await fetch(API_URL + '/api/token/refresh', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      refreshToken: refreshToken
    })
  });

  if (!response.ok) {
    await secureStorage.remove('refresh_token');
    throw new Error('Refresh failed');
  }

  var data = await response.json();
  accessToken = data.accessToken;

  if (data.refreshToken) {
    await secureStorage.set('refresh_token', data.refreshToken);
  }
}

async function apiFetch(path, options) {
  options = options || {};
  options.headers = options.headers || {};
  options.headers.Authorization = 'Bearer ' + accessToken;
  return fetch(API_URL + path, options);
}

async function logout() {
  try {
    await fetch(API_URL + '/api/logout', {
      method: 'POST',
      headers: {
        Authorization: 'Bearer ' + accessToken
      }
    });
  } finally {
    accessToken = null;
    await secureStorage.remove('refresh_token');
  }
}
