(function (global) {
  var COLORS = ['#3355ff', '#0e9f6e', '#c026d3', '#e11d48', '#d97706', '#0891b2', '#7c3aed', '#475569'];
  var $ = function (id) { return document.getElementById(id); };

  var session = {
    get: function (k) { try { return sessionStorage.getItem(k); } catch (e) { return null; } },
    set: function (k, v) { try { sessionStorage.setItem(k, v); } catch (e) {} },
    del: function (k) { try { sessionStorage.removeItem(k); } catch (e) {} }
  };

  var state = {
    feed: $('feed'),
    msgInput: $('msgInput'),
    sendBtn: $('sendBtn'),
    stomp: null,
    sub: null,
    connected: false,
    reconnectTimer: null,
    connectEpoch: 0,
    room: 'general',
    currentUser: null,
    authMode: 'login',
    rooms: [{ roomKey: 'general', code: 'general', name: 'General', isPrivate: false, requiresCode: false, hostUsername: null, joinCode: null }],
    unreadMap: {},
    historyToken: 0,
    lastMessageId: null,
    seenIds: {},
    liveBuffer: [],
    loadingHistory: false,
    readTimers: {}
  };

  try {
    var rawUser = session.get('t2m_auth');
    if (rawUser) state.currentUser = JSON.parse(rawUser);
    state.room = (session.get('t2m_room') || 'general').trim().toLowerCase() || 'general';
  } catch (e) {}

  function color(name) {
    var h = 0;
    for (var i = 0; i < name.length; i++) h = name.charCodeAt(i) + ((h << 5) - h);
    return COLORS[Math.abs(h) % COLORS.length];
  }

  function initials(name) {
    var p = (name || '?').trim().split(/\s+/);
    return (p.length === 1 ? p[0].substring(0, 2) : p[0][0] + p[1][0]).toUpperCase();
  }

  function slug(s) {
    return (s || '').toLowerCase().trim().replace(/[^a-z0-9_-]+/g, '-').replace(/^-+|-+$/g, '');
  }

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined) n.textContent = text;
    return n;
  }

  function scrollDown() { state.feed.scrollTop = state.feed.scrollHeight; }
  function updateSend() { state.sendBtn.disabled = !state.connected || !state.msgInput.value.trim(); }
  function isStompReady() { return !!(state.connected && state.stomp && state.stomp.connected); }

  function setSearchStatus(msg, isErr) {
    var n = $('searchStatus');
    if (!n) return;
    n.textContent = msg || '';
    n.className = 'status-note' + (isErr ? ' err' : '');
  }

  function renderMe() {
    var av = $('meAvatar');
    if (state.currentUser && state.currentUser.username) {
      av.textContent = initials(state.currentUser.username);
      av.style.background = color(state.currentUser.username);
      $('meName').textContent = state.currentUser.username;
      $('meSub').textContent = (state.currentUser.role || 'USER') + ' · #' + state.currentUser.id;
      $('logoutBtn').style.display = '';
    } else {
      av.textContent = '?';
      av.style.background = '#475569';
      $('meName').textContent = 'Guest';
      $('meSub').textContent = 'Sign in to join rooms';
      $('logoutBtn').style.display = 'none';
    }
    if (global.T2M.renderRoomHeader) global.T2M.renderRoomHeader();
  }

  function openAuth(mode) {
    state.authMode = mode || 'login';
    var isReg = state.authMode === 'register';
    $('tabLogin').setAttribute('aria-selected', String(!isReg));
    $('tabRegister').setAttribute('aria-selected', String(isReg));
    $('emailGroup').style.display = isReg ? '' : 'none';
    $('authEmail').required = isReg;
    $('authPassword').setAttribute('autocomplete', isReg ? 'new-password' : 'current-password');
    $('authSubmitBtn').textContent = isReg ? 'Create Account' : 'Login';
    $('authError').textContent = '';
    $('authModal').classList.add('open');
    $('authUsername').focus();
  }

  function closeAuth() { $('authModal').classList.remove('open'); }

  function submitAuth(e) {
    e.preventDefault();
    var username = $('authUsername').value.trim().toLowerCase();
    var password = $('authPassword').value;
    var email = $('authEmail').value.trim().toLowerCase();
    $('authError').textContent = '';

    var url = state.authMode === 'register' ? '/api/auth/register' : '/api/auth/login';
    var payload = state.authMode === 'register'
      ? { username: username, email: email, password: password }
      : { username: username, password: password };

    fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    })
      .then(function (res) {
        return res.json().then(function (data) {
          if (!res.ok) throw new Error(data.error || ('HTTP ' + res.status));
          return data;
        });
      })
      .then(function (user) {
        state.currentUser = user;
        session.set('t2m_auth', JSON.stringify(user));
        renderMe();
        closeAuth();
        global.T2M.fetchRooms().then(function () {
          var key = (state.room || 'general').trim().toLowerCase() || 'general';
          if (global.T2M.hasRoomKey && !global.T2M.hasRoomKey(key)) {
            key = 'general';
          }
          state.room = key;
          session.set('t2m_room', key);
          global.T2M.renderRoomHeader();
          if (isStompReady()) {
            global.T2M.subscribe(key);
            global.T2M.sendJoin();
          }
          global.T2M.loadHistory(key);
        });
      })
      .catch(function (err) {
        $('authError').textContent = err.message || 'Authentication failed';
      });
  }

  global.T2M = global.T2M || {};
  Object.assign(global.T2M, {
    $: $,
    session: session,
    state: state,
    color: color,
    initials: initials,
    slug: slug,
    el: el,
    scrollDown: scrollDown,
    updateSend: updateSend,
    isStompReady: isStompReady,
    setSearchStatus: setSearchStatus,
    renderMe: renderMe,
    openAuth: openAuth,
    closeAuth: closeAuth,
    submitAuth: submitAuth
  });
})(window);