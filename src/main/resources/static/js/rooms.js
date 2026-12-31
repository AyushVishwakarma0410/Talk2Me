(function (global) {
  var T2M = global.T2M;
  var $ = T2M.$;
  var state = T2M.state;
  var session = T2M.session;

  var searchScope = 'public'; // 'public' | 'private'
  var selectedPublicKey = null;

  function normalizeKey(value) {
    if (value == null) return '';
    return String(value).trim().toLowerCase();
  }

  function roomKeyOf(r) {
    if (!r) return 'general';
    var key = normalizeKey(r.roomKey);
    if (key) return key;
    return normalizeKey(r.code) === 'general' ? 'general' : '';
  }

  function roomLabelOf(r) {
    return (r && (r.name || r.code || r.roomKey)) || 'general';
  }

  function hasRoomKey(key) {
    var normalized = normalizeKey(key);
    if (!normalized) return false;
    return state.rooms.some(function (r) { return roomKeyOf(r) === normalized; });
  }

  function currentRoomMeta() {
    var current = normalizeKey(state.room);
    return state.rooms.find(function (r) { return roomKeyOf(r) === current; }) || null;
  }

  function renderPublicResults(matches) {
    var box = $('publicResultsBox');
    if (!box) return;
    box.innerHTML = '';

    if (searchScope !== 'public' || !Array.isArray(matches) || !matches.length) {
      box.style.display = 'none';
      return;
    }

    matches.forEach(function (room) {
      var key = normalizeKey(room.roomKey);
      var btn = T2M.el('button', 'result-item');
      btn.type = 'button';
      if (key === selectedPublicKey) btn.classList.add('is-selected');

      var title = '#' + (room.name || room.code || key);
      var host = room.hostUsername ? ('host: ' + room.hostUsername) : 'public';
      btn.textContent = title + ' · ' + host + ' [' + key + ']';

      btn.addEventListener('click', function () {
        selectedPublicKey = key;
        renderPublicResults(matches);
        T2M.setSearchStatus('Selected public room ' + key + '. Click Enter Room.', false);
      });
      box.appendChild(btn);
    });

    box.style.display = '';
  }

  function setSearchScope(scope) {
    searchScope = scope === 'private' ? 'private' : 'public';
    selectedPublicKey = null;

    var isPrivate = searchScope === 'private';
    var pubBtn = $('scopePublicBtn');
    var privBtn = $('scopePrivateBtn');
    if (pubBtn) {
      pubBtn.classList.toggle('is-active', !isPrivate);
      pubBtn.setAttribute('aria-pressed', String(!isPrivate));
    }
    if (privBtn) {
      privBtn.classList.toggle('is-active', isPrivate);
      privBtn.setAttribute('aria-pressed', String(isPrivate));
    }

    var searchBtn = $('searchBtn');
    if (searchBtn) searchBtn.style.display = isPrivate ? 'none' : '';

    var resultsBox = $('publicResultsBox');
    if (resultsBox) {
      resultsBox.innerHTML = '';
      resultsBox.style.display = 'none';
    }

    var privBox = $('privateGateBox');
    if (privBox) privBox.style.display = isPrivate ? '' : 'none';

    var enterBtn = $('enterRoomBtn');
    if (enterBtn) enterBtn.textContent = isPrivate ? 'Enter Private Room' : 'Enter Room';

    T2M.setSearchStatus(
      isPrivate
        ? 'Private lookup hides room lists. Enter room code, host username, and join code.'
        : 'Search public rooms by code.',
      false
    );
  }

  function renderRooms() {
    var list = $('rooms');
    list.innerHTML = '';
    var activeKey = normalizeKey(state.room);

    state.rooms.forEach(function (r) {
      var key = roomKeyOf(r);
      if (!key) return;

      var label = roomLabelOf(r);
      var li = T2M.el('li');
      var b = T2M.el('button', 'room');
      b.type = 'button';
      b.appendChild(T2M.el('span', 'hash', '#'));

      var labelWrap = T2M.el('span', 'room-label', label);
      if (r.hostUsername && key !== 'general') {
        labelWrap.title = label + ' · host: ' + r.hostUsername + ' (' + key + ')';
      }
      b.appendChild(labelWrap);

      if (r.hostUsername && key !== 'general') {
        b.appendChild(T2M.el('span', 'lock-tag', r.hostUsername));
      }
      if (r.isPrivate) {
        b.appendChild(T2M.el('span', 'lock-tag', 'Code'));
      }

      var unread = state.unreadMap[key] || 0;
      if (unread > 0 && key !== activeKey) {
        b.appendChild(T2M.el('span', 'unread-pill', String(unread)));
      }
      if (key === activeKey) {
        b.setAttribute('aria-current', 'true');
      }

      b.addEventListener('click', function () {
        T2M.activateRoom(key, { skipJoin: false });
      });
      li.appendChild(b);
      list.appendChild(li);
    });

    T2M.renderRoomHeader();
  }

  function fetchRooms() {
    var query = state.currentUser && state.currentUser.username
      ? ('?username=' + encodeURIComponent(state.currentUser.username))
      : '';
    return T2M.apiFetch('/api/rooms' + query)
      .then(function (res) {
        if (res.status === 401) {
          T2M.clearSession(false);
          throw new Error('401');
        }
        if (!res.ok) throw new Error(res.status);
        return T2M.parseBody(res);
      })
      .then(function (list) {
        if (Array.isArray(list) && list.length) {
          state.rooms = list;
        }
        var current = normalizeKey(state.room);
        if (!hasRoomKey(current)) {
          state.room = 'general';
          session.set('t2m_room', 'general');
        } else {
          state.room = current;
        }
        renderRooms();
        refreshUnreadAll();
      })
      .catch(function () {
        renderRooms();
      });
  }

  function refreshUnreadAll() {
    if (!state.currentUser || !state.currentUser.username) {
      state.unreadMap = {};
      renderRooms();
      return;
    }
    var username = state.currentUser.username;
    var tasks = state.rooms.map(function (r) {
      var key = roomKeyOf(r);
      if (!key) return Promise.resolve();
      return T2M.apiFetch('/api/rooms/' + encodeURIComponent(key) + '/unread?username=' + encodeURIComponent(username))
        .then(function (res) { return res.ok ? T2M.parseBody(res) : null; })
        .then(function (data) {
          if (data) state.unreadMap[key] = data.unreadCount || 0;
        })
        .catch(function () {});
    });
    Promise.all(tasks).then(renderRooms);
  }

  function markReadBackend(key, messageId) {
    var normalized = normalizeKey(key);
    if (!state.currentUser || !state.currentUser.username || !messageId) return;
    if (!hasRoomKey(normalized)) return;

    clearTimeout(state.readTimers[normalized]);
    state.readTimers[normalized] = setTimeout(function () {
      if (!hasRoomKey(normalized)) return;
      T2M.apiFetch('/api/rooms/' + encodeURIComponent(normalized) + '/read', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          username: state.currentUser.username,
          messageId: messageId
        })
      })
        .then(function (res) {
          if (!res.ok) return;
          state.unreadMap[normalized] = 0;
          renderRooms();
        })
        .catch(function () {});
    }, 350);
  }

  function searchPublicRooms() {
    if (searchScope !== 'public') {
      T2M.setSearchStatus('Switch to Public to browse rooms, or enter host + join code for Private.', true);
      return;
    }

    var raw = normalizeKey($('searchRoomInput').value);
    selectedPublicKey = null;
    renderPublicResults([]);

    if (!raw) {
      T2M.setSearchStatus('Enter a public room code to search.', true);
      return;
    }

    var query = '?code=' + encodeURIComponent(raw) +
      '&scope=public' +
      (state.currentUser && state.currentUser.username
        ? '&username=' + encodeURIComponent(state.currentUser.username)
        : '');

    T2M.apiFetch('/api/rooms/search' + query)
      .then(function (res) {
        return T2M.parseBody(res).then(function (data) {
          if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
          return data;
        });
      })
      .then(function (matches) {
        var list = Array.isArray(matches) ? matches : [];
        if (!list.length) {
          T2M.setSearchStatus('No public rooms found for "' + raw + '".', true);
          return;
        }
        selectedPublicKey = normalizeKey(list[0].roomKey);
        renderPublicResults(list);
        T2M.setSearchStatus(
          list.length === 1
            ? ('Found public room ' + selectedPublicKey + '. Click Enter Room.')
            : (list.length + ' public rooms found. Select one and click Enter Room.'),
          false
        );
      })
      .catch(function (err) {
        T2M.setSearchStatus(err.message || 'Search failed.', true);
      });
  }

  function afterEnterSuccess(enterData, clearPrivateInputs) {
    if (clearPrivateInputs) {
      if ($('hostNameInput')) $('hostNameInput').value = '';
      if ($('specialCodeInput')) $('specialCodeInput').value = '';
    }
    selectedPublicKey = null;
    renderPublicResults([]);

    var targetKey = normalizeKey(enterData.roomKey) || 'general';
    T2M.setSearchStatus('Entered room (' + targetKey + ').', false);
    return fetchRooms()
      .then(function () { return targetKey; })
      .then(function (key) {
        state.room = key;
        session.set('t2m_room', key);
        T2M.activateRoom(key, { skipJoin: false });
      });
  }

  function bindRoomEvents() {
    var pubBtn = $('scopePublicBtn');
    var privBtn = $('scopePrivateBtn');
    if (pubBtn) pubBtn.addEventListener('click', function () { setSearchScope('public'); });
    if (privBtn) privBtn.addEventListener('click', function () { setSearchScope('private'); });

    var searchInput = $('searchRoomInput');
    if (searchInput) {
      searchInput.addEventListener('input', function () {
        selectedPublicKey = null;
        renderPublicResults([]);
      });
    }

    var leaveRoomBtn = $('leaveRoomBtn');
    if (leaveRoomBtn) {
      leaveRoomBtn.addEventListener('click', function () {
        if (!state.currentUser || !state.currentUser.username) return;
        var meta = currentRoomMeta();
        var label = roomLabelOf(meta);
        if (!confirm('Leave #' + label + '? You will need the host code to enter again.')) return;

        var leavingKey = normalizeKey(state.room);
        T2M.apiFetch('/api/rooms/' + encodeURIComponent(leavingKey) + '/leave', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username: state.currentUser.username })
        })
          .then(function (res) {
            return T2M.parseBody(res).then(function (data) {
              if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
              return data;
            });
          })
          .then(function () {
            delete state.unreadMap[leavingKey];
            state.room = 'general';
            session.set('t2m_room', 'general');
            T2M.setSearchStatus('Left #' + label + '.', false);
            return fetchRooms();
          })
          .then(function () {
            T2M.activateRoom('general', { skipJoin: true });
          })
          .catch(function (err) {
            T2M.setSearchStatus(err.message || 'Could not leave room.', true);
          });
      });
    }

    $('refreshRoomsBtn').addEventListener('click', fetchRooms);
    $('searchBtn').addEventListener('click', searchPublicRooms);

    $('searchEnterForm').addEventListener('submit', function (e) {
      e.preventDefault();
      if (!state.currentUser || !state.currentUser.username) {
        T2M.openAuth('login');
        return;
      }

      var code = normalizeKey($('searchRoomInput').value);

      if (searchScope === 'private') {
        var hostUsername = (($('hostNameInput') && $('hostNameInput').value) || '').trim();
        var joinCode = (($('specialCodeInput') && $('specialCodeInput').value) || '').trim();

        if (!code || !hostUsername || !joinCode) {
          T2M.setSearchStatus('Private entry requires room code, host username, and join code.', true);
          return;
        }

        T2M.apiFetch('/api/rooms/enter-private', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            username: state.currentUser.username,
            code: code,
            hostUsername: hostUsername,
            joinCode: joinCode
          })
        })
          .then(function (res) {
            return T2M.parseBody(res).then(function (data) {
              if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
              return data;
            });
          })
          .then(function (enterData) { return afterEnterSuccess(enterData, true); })
          .catch(function (err) {
            T2M.setSearchStatus(err.message || 'Could not enter private room.', true);
          });
        return;
      }

      var targetKey = selectedPublicKey || code;
      if (!targetKey) {
        T2M.setSearchStatus('Enter a public room code first.', true);
        return;
      }

      T2M.apiFetch('/api/rooms/' + encodeURIComponent(targetKey) + '/enter', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: state.currentUser.username, code: '' })
      })
        .then(function (res) {
          return T2M.parseBody(res).then(function (data) {
            if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
            return data;
          });
        })
        .then(function (enterData) { return afterEnterSuccess(enterData, false); })
        .catch(function (err) {
          T2M.setSearchStatus(err.message || 'Could not enter room.', true);
        });
    });

    $('createRoomForm').addEventListener('submit', function (e) {
      e.preventDefault();
      var rawName = ($('createRoomInput').value || '').trim();
      var code = T2M.slug(rawName);
      if (!code) return;

      var isPrivate = $('createPrivateCheckbox').checked;
      if (isPrivate && (!state.currentUser || !state.currentUser.username)) {
        T2M.openAuth('login');
        return;
      }

      $('createRoomInput').value = '';
      T2M.apiFetch('/api/rooms', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          code: code,
          name: rawName,
          creatorUsername: state.currentUser ? state.currentUser.username : null,
          isPrivate: isPrivate
        })
      })
        .then(function (res) {
          return T2M.parseBody(res).then(function (data) {
            if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
            return data;
          });
        })
        .then(function (created) {
          var targetKey = normalizeKey(created.roomKey) || 'general';
          if (created.joinCode) {
            T2M.setSearchStatus(
              'Created #' + created.name + ' (' + targetKey + ') · Join code: ' + created.joinCode,
              false
            );
          }
          return fetchRooms().then(function () { return targetKey; });
        })
        .then(function (targetKey) {
          state.room = targetKey;
          session.set('t2m_room', targetKey);
          T2M.activateRoom(targetKey, { skipJoin: true });
        })
        .catch(function (err) {
          T2M.setSearchStatus(err.message || 'Create failed.', true);
        });
    });

    $('rotateCodeBtn').addEventListener('click', function () {
      if (!state.currentUser || !state.currentUser.username) return;
      var targetKey = normalizeKey(state.room);
      if (!targetKey) return;

      T2M.apiFetch('/api/rooms/' + encodeURIComponent(targetKey) + '/rotate-code', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: state.currentUser.username })
      })
        .then(function (res) {
          return T2M.parseBody(res).then(function (data) {
            if (!res.ok) throw new Error(data.message || data.error || ('HTTP ' + res.status));
            return data;
          });
        })
        .then(function (info) {
          T2M.setSearchStatus('New join code for ' + info.roomKey + ': ' + info.joinCode, false);
          return fetchRooms();
        })
        .catch(function (err) {
          T2M.setSearchStatus(err.message || 'Rotate failed.', true);
        });
    });

    setSearchScope('public');
  }

  Object.assign(T2M, {
    roomKeyOf: roomKeyOf,
    roomLabelOf: roomLabelOf,
    hasRoomKey: hasRoomKey,
    currentRoomMeta: currentRoomMeta,
    renderRooms: renderRooms,
    fetchRooms: fetchRooms,
    refreshUnreadAll: refreshUnreadAll,
    markReadBackend: markReadBackend,
    bindRoomEvents: bindRoomEvents
  });
})(window);