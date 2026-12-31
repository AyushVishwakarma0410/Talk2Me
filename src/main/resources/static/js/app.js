(function (global) {
  var T2M = global.T2M;
  var $= T2M.$;
  var state = T2M.state;
  var session = T2M.session;

  function activeRoomDisplayName() {
    var meta = T2M.currentRoomMeta();
    return (meta && (meta.name || meta.code)) || state.room;
  }

  function renderRoomHeader() {
    var displayName = activeRoomDisplayName();
    $('roomTitle').textContent = displayName;
    state.msgInput.placeholder = 'Message #' + displayName;
    var meta = T2M.currentRoomMeta();
    var hostName = meta && meta.hostUsername ? meta.hostUsername : 'none';
    var isPrivateRoom = !!(meta && meta.isPrivate);

    $('hostInfo').textContent = 'Host: ' + hostName + (isPrivateRoom ? ' · Private' : ' · Public');

    var isHost = !!(state.currentUser && state.currentUser.username && meta && meta.hostUsername &&
      meta.hostUsername.toLowerCase() === state.currentUser.username.toLowerCase());

    $('rotateCodeBtn').style.display = isHost ? '' : 'none';
    if ($('leaveRoomBtn')) {$('leaveRoomBtn').style.display = (meta && isPrivateRoom && !isHost && state.currentUser) ? '' : 'none';
    }
    $('clearBtn').style.display = (meta && (!isPrivateRoom || isHost)) ? '' : 'none';

    if (isHost && meta && meta.joinCode) {
      $('hostCodeChip').style.display = '';$('hostCodeChip').textContent = 'Code: ' + meta.joinCode;
    } else {
      $('hostCodeChip').style.display = 'none';$('hostCodeChip').textContent = '';
    }
  }

  function showEmpty() {
    if (state.feed.querySelector('.msg, .sys')) return;
    var displayName = activeRoomDisplayName();
    var e = T2M.el('div', 'empty');
    e.appendChild(T2M.el('b', '', 'No messages in #' + displayName + ' yet'));
    e.appendChild(T2M.el('span', '', 'Say hello to get things started.'));
    state.feed.appendChild(e);
  }

  function finishMessageMeta(m, fromHistory) {
    var msgRoom = (m.roomId || '').trim().toLowerCase();
    if (msgRoom && msgRoom !== state.room) {
      state.unreadMap[msgRoom] = (state.unreadMap[msgRoom] || 0) + 1;
      T2M.renderRooms();
    } else if (!fromHistory && typeof m.id === 'number') {
      T2M.markReadBackend(state.room, m.id);
    }
  }

  function render(m, fromHistory) {
    if (!m) return;
    if (typeof m.id === 'number') {
      if (state.seenIds[m.id]) return;
      state.seenIds[m.id] = true;
    }

    var empty = state.feed.querySelector('.empty');
    if (empty) empty.remove();

    if (typeof m.id === 'number' && (!state.lastMessageId || m.id > state.lastMessageId)) {
      state.lastMessageId = m.id;
    }

    if (m.type === 'CLEAR') {
      state.feed.innerHTML = '';
      state.seenIds = {};
      state.lastMessageId = null;
      showEmpty();
      return;
    }
    if (m.type === 'JOIN' || m.type === 'LEAVE') {
      state.feed.appendChild(
        T2M.el(
          'div',
          'sys',
          m.content || ((m.sender || 'Someone') + (m.type === 'JOIN' ? ' joined' : ' left'))
        )
      );
      T2M.scrollDown();
      finishMessageMeta(m, fromHistory);
      return;
    }

    var activeName = state.currentUser && state.currentUser.username;
    var mine = activeName && m.sender && m.sender.toLowerCase() === activeName.toLowerCase();
    var row = T2M.el('div', 'msg ' + (mine ? 'sent' : 'recv'));

    var av = T2M.el('div', 'avatar', T2M.initials(m.sender));
    av.style.background = T2M.color(m.sender || '?');
    av.style.width = av.style.height = '30px';

    var bubble = T2M.el('div', 'bubble');
    var meta = T2M.el('div', 'meta');
    meta.appendChild(T2M.el('span', 'who', m.sender || 'Unknown'));
    meta.appendChild(T2M.el('span', 'when', m.formattedTime || ''));
    bubble.appendChild(meta);
    bubble.appendChild(document.createTextNode(m.content || ''));

    row.appendChild(av);
    row.appendChild(bubble);
    state.feed.appendChild(row);
    T2M.scrollDown();

    finishMessageMeta(m, fromHistory);
  }

  function loadHistory(r) {
    var token = ++state.historyToken;
    state.liveBuffer = [];
    state.loadingHistory = true;
    state.feed.classList.add('loading');

    var q = '?roomId=' + encodeURIComponent(r) +
      (state.currentUser && state.currentUser.username
        ? '&username=' + encodeURIComponent(state.currentUser.username)
        : '');

    T2M.apiFetch('/history' + q)
      .then(function (res) {
        if (res.status === 401) {
          T2M.clearSession(true);
          throw new Error('401');
        }
        if (!res.ok) throw new Error(res.status);
        return T2M.parseBody(res);
      })
      .then(function (list) {
        if (token !== state.historyToken) return;
        state.loadingHistory = false;
        state.feed.innerHTML = '';
        state.seenIds = {};
        state.lastMessageId = null;

        (Array.isArray(list) ? list : []).forEach(function (m) { render(m, true); });
        state.liveBuffer.forEach(function (m) {
          var incomingKey = (m.roomId || '').trim().toLowerCase();
          if (!incomingKey || incomingKey === r) render(m, false);
        });
        state.liveBuffer = [];

        showEmpty();
        T2M.scrollDown();
        if (state.lastMessageId) T2M.markReadBackend(r, state.lastMessageId);
      })
      .catch(function (err) {
        if (token !== state.historyToken) return;
        state.loadingHistory = false;
        state.liveBuffer = [];
        state.feed.innerHTML = '';
        var msg = (err && err.message === '401')
          ? 'Session expired. Sign in again to view room history.'
          : 'Couldn’t load history. Check that the server is running, or sign in for private rooms.';
        state.feed.appendChild(T2M.el('div', 'empty', msg));
      })
      .then(function () {
        if (token === state.historyToken) state.feed.classList.remove('loading');
      });
  }

  function activateRoom(r, opts) {
    opts = opts || {};
    $('shell').classList.remove('nav-open');
    var key = (r || 'general').trim().toLowerCase() || 'general';
    state.room = key;
    session.set('t2m_room', key);
    state.lastMessageId = null;
    state.seenIds = {};
    state.liveBuffer = [];
    T2M.renderRooms();
    state.feed.innerHTML = '';
    if (T2M.isStompReady()) {
      T2M.subscribe(key);
      if (!opts.skipJoin) T2M.sendJoin();
    }
    loadHistory(key);
    T2M.refreshUnreadAll();
  }

  Object.assign(T2M, {
    renderRoomHeader: renderRoomHeader,
    showEmpty: showEmpty,
    render: render,
    loadHistory: loadHistory,
    activateRoom: activateRoom
  });

  // Wiring
  $('composer').addEventListener('submit', function (e) { e.preventDefault(); T2M.send(); });
  state.msgInput.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); T2M.send(); }
  });
  state.msgInput.addEventListener('input', function () {
    state.msgInput.style.height = 'auto';
    state.msgInput.style.height = Math.min(state.msgInput.scrollHeight, 120) + 'px';
    T2M.updateSend();
  });

  $('openAuthBtn').addEventListener('click', function () { T2M.openAuth('login'); });$('closeAuthBtn').addEventListener('click', T2M.closeAuth);
  $('tabLogin').addEventListener('click', function () { T2M.openAuth('login'); });$('tabRegister').addEventListener('click', function () { T2M.openAuth('register'); });
  $('authForm').addEventListener('submit', T2M.submitAuth);$('logoutBtn').addEventListener('click', function () {
    var rt = state.refreshToken || session.get('t2m_refresh_token');
    if (rt) {
      fetch('/api/auth/logout', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: rt })
      }).catch(function () {});
    }
    state.unreadMap = {};
    state.room = 'general';
    session.set('t2m_room', state.room);
    T2M.clearSession(true);
    T2M.fetchRooms().then(function () { activateRoom('general', { skipJoin: true }); });
  });

  T2M.bindRoomEvents();

  $('clearBtn').addEventListener('click', function () {
    var displayName = activeRoomDisplayName();
    if (!confirm('Delete all messages in #' + displayName + '? This can’t be undone.')) return;
    var q = state.currentUser && state.currentUser.username
      ? ('?roomId=' + encodeURIComponent(state.room) + '&username=' + encodeURIComponent(state.currentUser.username))
      : ('?roomId=' + encodeURIComponent(state.room));
    T2M.apiFetch('/history' + q, { method: 'DELETE' })
      .then(function (res) {
        if (res.status === 401) {
          T2M.clearSession(true);
          throw new Error('Session expired');
        }
        if (!res.ok) {
          return T2M.parseBody(res).then(function (d) {
            throw new Error(d.message || d.error || ('HTTP ' + res.status));
          });
        }
        state.feed.innerHTML = '';
        state.seenIds = {};
        state.lastMessageId = null;
        showEmpty();
      })
      .catch(function (err) { alert('Couldn’t clear the history: ' + err.message); });
  });

  $('menuBtn').addEventListener('click', function () {$('shell').classList.toggle('nav-open'); });

  // Boot
  T2M.renderMe();
  T2M.setStatus(false);
  T2M.fetchRooms().then(function () {
    var key = (state.room || 'general').trim().toLowerCase() || 'general';
    if (!T2M.hasRoomKey(key)) {
      activateRoom('general', { skipJoin: true });
    } else {
      loadHistory(key);
    }
  });
  T2M.connect();
})(window);