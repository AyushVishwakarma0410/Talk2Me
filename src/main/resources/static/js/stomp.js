(function (global) {
  var T2M = global.T2M;
  var $ = T2M.$;
  var state = T2M.state;

  function normalizeRoomKey(r) {
    var key = (r == null ? state.room : r);
    if (typeof key !== 'string') return 'general';
    key = key.trim().toLowerCase();
    return key || 'general';
  }

  function isStompReady() {
    return Boolean(state.connected && state.stomp && state.stomp.connected);
  }

  function setStatus(on) {
    state.connected = Boolean(on);
    var b = $('badge');
    if (b) {
      b.className = 'badge ' + (state.connected ? 'on' : 'off');
    }
    var badgeText = $('badgeText');
    if (badgeText) {
      badgeText.textContent = state.connected ? 'Connected' : 'Reconnecting';
    }
    if (typeof T2M.updateSend === 'function') {
      T2M.updateSend();
    }
  }

  function subscribe(r) {
    var roomKey = normalizeRoomKey(r);
    state.room = roomKey;

    if (!state.stomp || !state.stomp.connected) return;
    if (state.sub) {
      try { state.sub.unsubscribe(); } catch (e) {}
      state.sub = null;
    }

    var topic = '/topic/room/' + roomKey;
    state.sub = state.stomp.subscribe(topic, function (frame) {
      if (!frame || !frame.body) return;
      var m;
      try {
        m = JSON.parse(frame.body);
      } catch (e) {
        return;
      }
      var incomingKey = normalizeRoomKey(m.roomId || state.room);
      if (m.roomId && incomingKey !== state.room) return;

      if (state.loadingHistory) {
        state.liveBuffer = state.liveBuffer || [];
        state.liveBuffer.push(m);
        return;
      }
      T2M.render(m, false);
    });
  }

  function sendJoin() {
    if (!state.currentUser || !state.currentUser.username || !isStompReady()) return;
    var roomKey = normalizeRoomKey(state.room);
    state.stomp.send('/app/chat/' + roomKey + '/addUser', {}, JSON.stringify({
      sender: state.currentUser.username,
      roomId: roomKey,
      type: 'JOIN'
    }));
  }

  function connect() {
    clearTimeout(state.reconnectTimer);
    var socket = new SockJS('/chat-socket');
    state.stomp = Stomp.over(socket);
    state.stomp.debug = null;

    var connectEpoch = (state.connectEpoch || 0) + 1;
    state.connectEpoch = connectEpoch;

    state.stomp.connect({}, function () {
      if (state.connectEpoch !== connectEpoch) return;
      var roomKey = normalizeRoomKey(state.room);
      setStatus(true);
      subscribe(roomKey);
      if (typeof T2M.loadHistory === 'function') {
        T2M.loadHistory(roomKey);
      }
      sendJoin();
    }, function () {
      if (state.connectEpoch !== connectEpoch) return;
      setStatus(false);
      state.sub = null;
      state.reconnectTimer = setTimeout(connect, 3000);
    });
  }

  function send() {
    var text = state.msgInput.value.trim();
    if (!text) return;
    if (!state.currentUser || !state.currentUser.username) {
      T2M.setSearchStatus('Sign in before sending messages.', true);
      T2M.openAuth('login');
      return;
    }
    if (!isStompReady()) {
      T2M.setSearchStatus('WebSocket is still reconnecting. Try again in a moment.', true);
      return;
    }

    var roomKey = normalizeRoomKey(state.room);
    state.stomp.send('/app/chat/' + roomKey + '/send', {}, JSON.stringify({
      sender: state.currentUser.username,
      roomId: roomKey,
      content: text
    }));

    state.msgInput.value = '';
    state.msgInput.style.height = 'auto';
    if (typeof T2M.updateSend === 'function') {
      T2M.updateSend();
    }
    state.msgInput.focus();
  }

  Object.assign(T2M, {
    isStompReady: isStompReady,
    setStatus: setStatus,
    subscribe: subscribe,
    sendJoin: sendJoin,
    connect: connect,
    send: send
  });
})(window);