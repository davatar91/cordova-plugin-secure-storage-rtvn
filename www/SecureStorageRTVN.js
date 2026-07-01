'use strict';

var exec = require('cordova/exec');

var SERVICE = 'SecureStorageRTVN';

function isFunction(value) {
  return typeof value === 'function';
}

function requireKey(key) {
  if (typeof key !== 'string' || key.trim().length === 0) {
    throw new Error('key must be a non-empty string');
  }
}

function requireValue(value) {
  if (typeof value !== 'string') {
    throw new Error('value must be a string');
  }
}

function callNative(action, args, success, failure) {
  return new Promise(function(resolve, reject) {
    exec(
      function(result) {
        if (isFunction(success)) {
          success(result);
        }
        resolve(result);
      },
      function(error) {
        if (isFunction(failure)) {
          failure(error);
        }
        reject(error);
      },
      SERVICE,
      action,
      args || []
    );
  });
}

module.exports = {
  set: function(key, value, success, failure) {
    requireKey(key);
    requireValue(value);
    return callNative('set', [key, value], success, failure);
  },

  get: function(key, success, failure) {
    requireKey(key);
    return callNative('get', [key], success, failure);
  },

  remove: function(key, success, failure) {
    requireKey(key);
    return callNative('remove', [key], success, failure);
  },

  clear: function(success, failure) {
    return callNative('clear', [], success, failure);
  },

  has: function(key, success, failure) {
    requireKey(key);
    return callNative('has', [key], success, failure);
  },

  canRead: function(key, success, failure) {
    requireKey(key);
    return callNative('canRead', [key], success, failure);
  }
};
