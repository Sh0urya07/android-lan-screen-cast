package com.lancast.screenbroadcaster.network

/**
 * Self-contained HTML5 viewer page served at GET / for any browser on the LAN.
 */
object ViewerHtml {

    fun buildPage(): String = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>LAN Screen Cast</title>
  <style>
    :root {
      --bg: #090d16;
      --panel: rgba(15, 23, 42, 0.88);
      --border: rgba(148, 163, 184, 0.18);
      --text: #f1f5f9;
      --muted: #94a3b8;
      --accent: #38bdf8;
      --ok: #22c55e;
      --warn: #f59e0b;
      --err: #ef4444;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    html, body {
      width: 100%;
      height: 100%;
      background: var(--bg);
      color: var(--text);
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      overflow: hidden;
    }
    .app {
      display: flex;
      flex-direction: column;
      width: 100%;
      height: 100%;
    }
    .topbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      padding: 10px 16px;
      background: var(--panel);
      border-bottom: 1px solid var(--border);
      backdrop-filter: blur(12px);
      z-index: 10;
      flex-wrap: wrap;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 10px;
      font-weight: 600;
      font-size: 15px;
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: 999px;
      background: var(--warn);
      box-shadow: 0 0 10px currentColor;
    }
    .dot.live { background: var(--ok); color: var(--ok); }
    .dot.error { background: var(--err); color: var(--err); }
    .meta {
      display: flex;
      align-items: center;
      gap: 12px;
      font-size: 13px;
      color: var(--muted);
    }
    .controls {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }
    button {
      appearance: none;
      border: 1px solid var(--border);
      background: rgba(30, 41, 59, 0.85);
      color: var(--text);
      padding: 7px 12px;
      border-radius: 8px;
      font-size: 13px;
      font-weight: 500;
      cursor: pointer;
      transition: background 0.15s ease, border-color 0.15s ease;
    }
    button:hover {
      background: rgba(51, 65, 85, 0.95);
      border-color: rgba(56, 189, 248, 0.5);
    }
    button:disabled {
      opacity: 0.45;
      cursor: not-allowed;
    }
    button.primary {
      background: var(--accent);
      color: #082f49;
      border-color: transparent;
      font-weight: 600;
    }
    button.sound-on {
      background: rgba(34, 197, 94, 0.22);
      border-color: rgba(34, 197, 94, 0.65);
      color: #bbf7d0;
    }
    .vol-wrap {
      display: flex;
      align-items: center;
      gap: 6px;
      color: var(--muted);
      font-size: 12px;
    }
    .vol-wrap.hidden { display: none; }
    input[type="range"] {
      width: 72px;
      accent-color: var(--accent);
    }
    .stage {
      position: relative;
      flex: 1;
      display: flex;
      align-items: center;
      justify-content: center;
      overflow: hidden;
      background: radial-gradient(circle at center, #111827 0%, #060911 100%);
    }
    #stream {
      max-width: 100%;
      max-height: 100%;
      object-fit: contain;
      user-select: none;
      -webkit-user-drag: none;
      transition: transform 0.2s ease;
    }
    #stream.cover {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    #stream.actual {
      max-width: none;
      max-height: none;
      width: auto;
      height: auto;
    }
    .overlay {
      position: absolute;
      inset: 0;
      display: flex;
      align-items: center;
      justify-content: center;
      background: rgba(6, 9, 17, 0.86);
      backdrop-filter: blur(8px);
      z-index: 20;
      padding: 20px;
    }
    .overlay.hidden { display: none; }
    .card {
      width: 100%;
      max-width: 360px;
      background: #0f172a;
      border: 1px solid var(--border);
      border-radius: 16px;
      padding: 24px;
      box-shadow: 0 20px 50px rgba(0, 0, 0, 0.5);
      text-align: center;
    }
    .card h2 { font-size: 18px; margin-bottom: 8px; }
    .card p { font-size: 13px; color: var(--muted); margin-bottom: 16px; }
    .card input {
      width: 100%;
      padding: 11px 14px;
      border-radius: 10px;
      border: 1px solid var(--border);
      background: #020617;
      color: var(--text);
      font-size: 16px;
      text-align: center;
      letter-spacing: 0.2em;
      margin-bottom: 12px;
      outline: none;
    }
    .card input:focus { border-color: var(--accent); }
    .pin-error {
      color: #fca5a5;
      font-size: 12px;
      min-height: 16px;
      margin-bottom: 10px;
    }
  </style>
</head>
<body>
  <div class="app" id="appRoot">
    <header class="topbar">
      <div class="brand">
        <span class="dot" id="statusDot"></span>
        <span>LAN Screen Cast</span>
        <span class="meta" id="statusText">Connecting...</span>
      </div>
      <div class="meta">
        <span id="resInfo">-- x --</span>
        <span id="fpsInfo">-- FPS</span>
        <span id="viewerInfo">0 viewers</span>
      </div>
      <div class="controls">
        <button id="soundBtn" type="button" disabled>Sound: Off</button>
        <label class="vol-wrap hidden" id="volWrap">
          <span>Vol</span>
          <input id="volSlider" type="range" min="0" max="100" value="100" />
        </label>
        <button id="pauseBtn" type="button">Pause</button>
        <button id="fitBtn" type="button">Fit: Contain</button>
        <button id="rotateBtn" type="button">Rotate: 0&deg;</button>
        <button id="snapBtn" type="button">Snapshot</button>
        <button id="fsBtn" class="primary" type="button">Fullscreen</button>
      </div>
    </header>

    <main class="stage">
      <img id="stream" alt="Android Screen Broadcast" />
      <div class="overlay hidden" id="pinOverlay">
        <form class="card" id="pinForm">
          <h2>Enter Broadcast PIN</h2>
          <p>This stream is protected by a PIN configured on the Android device.</p>
          <input id="pinInput" type="password" inputmode="numeric" autocomplete="off" placeholder="PIN" required />
          <div class="pin-error" id="pinError"></div>
          <button type="submit" class="primary" style="width:100%;">Unlock Stream</button>
        </form>
      </div>
    </main>
  </div>

  <script>
    (function() {
      const streamImg = document.getElementById('stream');
      const statusDot = document.getElementById('statusDot');
      const statusText = document.getElementById('statusText');
      const resInfo = document.getElementById('resInfo');
      const fpsInfo = document.getElementById('fpsInfo');
      const viewerInfo = document.getElementById('viewerInfo');
      const soundBtn = document.getElementById('soundBtn');
      const volWrap = document.getElementById('volWrap');
      const volSlider = document.getElementById('volSlider');
      const pauseBtn = document.getElementById('pauseBtn');
      const fitBtn = document.getElementById('fitBtn');
      const rotateBtn = document.getElementById('rotateBtn');
      const snapBtn = document.getElementById('snapBtn');
      const fsBtn = document.getElementById('fsBtn');
      const pinOverlay = document.getElementById('pinOverlay');
      const pinForm = document.getElementById('pinForm');
      const pinInput = document.getElementById('pinInput');
      const pinError = document.getElementById('pinError');
      const appRoot = document.getElementById('appRoot');

      const fitModes = ['contain', 'cover', 'actual'];
      let fitIndex = 0;
      let rotation = 0;
      let paused = false;
      let reconnectTimer = null;
      let authenticated = false;

      let serverAudioEnabled = false;
      let serverSampleRate = 44100;
      let soundActive = false;
      let audioCtx = null;
      let gainNode = null;
      let audioWs = null;
      let nextPlayTime = 0;

      function setStatus(state, text) {
        statusDot.className = 'dot ' + (state || '');
        statusText.textContent = text;
      }

      function connectStream() {
        if (paused || !authenticated) return;
        clearTimeout(reconnectTimer);
        setStatus('', 'Connecting...');
        streamImg.src = '/stream.mjpg?t=' + Date.now();
      }

      function scheduleReconnect() {
        if (paused || !authenticated) return;
        clearTimeout(reconnectTimer);
        setStatus('error', 'Reconnecting...');
        reconnectTimer = setTimeout(connectStream, 1200);
      }

      function updateSoundButton() {
        if (!serverAudioEnabled) {
          soundBtn.disabled = true;
          soundBtn.className = '';
          soundBtn.textContent = 'Sound: N/A';
          volWrap.classList.add('hidden');
          stopAudio();
          return;
        }
        soundBtn.disabled = false;
        if (soundActive) {
          soundBtn.className = 'sound-on';
          soundBtn.textContent = 'Sound: On';
          volWrap.classList.remove('hidden');
        } else {
          soundBtn.className = '';
          soundBtn.textContent = 'Enable Sound';
          volWrap.classList.add('hidden');
        }
      }

      async function startAudio() {
        if (!serverAudioEnabled || !authenticated || paused) return;
        stopAudio(false);
        const Ctx = window.AudioContext || window.webkitAudioContext;
        if (!Ctx) return;
        if (!audioCtx) {
          audioCtx = new Ctx({ sampleRate: serverSampleRate });
          gainNode = audioCtx.createGain();
          gainNode.gain.value = Number(volSlider.value) / 100;
          gainNode.connect(audioCtx.destination);
        }
        if (audioCtx.state === 'suspended') {
          await audioCtx.resume();
        }
        nextPlayTime = audioCtx.currentTime + 0.06;

        const wsProto = location.protocol === 'https:' ? 'wss://' : 'ws://';
        audioWs = new WebSocket(wsProto + location.host + '/ws/audio');
        audioWs.binaryType = 'arraybuffer';
        audioWs.onmessage = function(evt) {
          if (!soundActive || !audioCtx || !(evt.data instanceof ArrayBuffer)) return;
          const bytes = evt.data;
          const sampleCount = Math.floor(bytes.byteLength / 2);
          if (sampleCount <= 0) return;

          const view = new DataView(bytes);
          const audioBuffer = audioCtx.createBuffer(1, sampleCount, serverSampleRate);
          const channel = audioBuffer.getChannelData(0);
          for (let i = 0; i < sampleCount; i++) {
            channel[i] = view.getInt16(i * 2, true) / 32768.0;
          }

          const now = audioCtx.currentTime;
          if (nextPlayTime < now || nextPlayTime > now + 0.25) {
            nextPlayTime = now + 0.06;
          }
          const src = audioCtx.createBufferSource();
          src.buffer = audioBuffer;
          src.connect(gainNode);
          src.start(nextPlayTime);
          nextPlayTime += audioBuffer.duration;
        };
        audioWs.onclose = function() {
          if (soundActive && serverAudioEnabled && !paused) {
            setTimeout(function() {
              if (soundActive) startAudio();
            }, 1200);
          }
        };
        soundActive = true;
        updateSoundButton();
      }

      function stopAudio(resetFlag = true) {
        if (resetFlag) soundActive = false;
        if (audioWs) {
          try { audioWs.close(); } catch (e) {}
          audioWs = null;
        }
        if (resetFlag) updateSoundButton();
      }

      soundBtn.addEventListener('click', function() {
        if (!serverAudioEnabled) return;
        if (soundActive) {
          stopAudio(true);
        } else {
          soundActive = true;
          startAudio();
        }
      });

      volSlider.addEventListener('input', function() {
        if (gainNode) {
          gainNode.gain.value = Number(volSlider.value) / 100;
        }
      });

      streamImg.addEventListener('load', function() {
        setStatus('live', 'Live');
      });

      streamImg.addEventListener('error', function() {
        if (!paused) scheduleReconnect();
      });

      pauseBtn.addEventListener('click', function() {
        paused = !paused;
        pauseBtn.textContent = paused ? 'Resume' : 'Pause';
        if (paused) {
          clearTimeout(reconnectTimer);
          streamImg.removeAttribute('src');
          stopAudio(false);
          setStatus('', 'Paused');
        } else {
          connectStream();
          if (soundActive) startAudio();
        }
      });

      fitBtn.addEventListener('click', function() {
        fitIndex = (fitIndex + 1) % fitModes.length;
        const mode = fitModes[fitIndex];
        streamImg.classList.remove('cover', 'actual');
        if (mode !== 'contain') streamImg.classList.add(mode);
        const labels = { contain: 'Fit: Contain', cover: 'Fit: Fill', actual: 'Fit: 1:1' };
        fitBtn.textContent = labels[mode];
      });

      rotateBtn.addEventListener('click', function() {
        rotation = (rotation + 90) % 360;
        streamImg.style.transform = rotation === 0 ? '' : 'rotate(' + rotation + 'deg)';
        rotateBtn.textContent = 'Rotate: ' + rotation + '\u00B0';
      });

      snapBtn.addEventListener('click', function() {
        const a = document.createElement('a');
        a.href = '/snapshot.jpg?t=' + Date.now();
        a.download = 'android-screen-' + Date.now() + '.jpg';
        document.body.appendChild(a);
        a.click();
        a.remove();
      });

      fsBtn.addEventListener('click', function() {
        if (!document.fullscreenElement) {
          appRoot.requestFullscreen().catch(function() {});
        } else {
          document.exitFullscreen().catch(function() {});
        }
      });

      document.addEventListener('fullscreenchange', function() {
        fsBtn.textContent = document.fullscreenElement ? 'Exit Fullscreen' : 'Fullscreen';
      });

      pinForm.addEventListener('submit', async function(e) {
        e.preventDefault();
        pinError.textContent = '';
        try {
          const resp = await fetch('/api/auth', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ pin: pinInput.value })
          });
          if (resp.ok) {
            authenticated = true;
            pinOverlay.classList.add('hidden');
            connectStream();
          } else {
            pinError.textContent = 'Incorrect PIN. Try again.';
            pinInput.select();
          }
        } catch (err) {
          pinError.textContent = 'Network error. Check Wi-Fi connection.';
        }
      });

      async function pollStatus() {
        try {
          const resp = await fetch('/api/status', { cache: 'no-store' });
          if (!resp.ok) return;
          const data = await resp.json();
          if (data.width && data.height) {
            resInfo.textContent = data.width + ' \u00D7 ' + data.height;
          }
          fpsInfo.textContent = (data.fps || 0) + ' FPS';
          viewerInfo.textContent = (data.viewers || 0) + (data.viewers === 1 ? ' viewer' : ' viewers');

          serverAudioEnabled = Boolean(data.audioEnabled);
          if (data.sampleRate) serverSampleRate = data.sampleRate;
          updateSoundButton();

          if (data.authRequired && !data.authenticated) {
            authenticated = false;
            pinOverlay.classList.remove('hidden');
          } else if (!authenticated) {
            authenticated = true;
            pinOverlay.classList.add('hidden');
            connectStream();
          }
        } catch (err) {
          setStatus('error', 'Host Unreachable');
        }
      }

      pollStatus();
      setInterval(pollStatus, 2000);
    })();
  </script>
</body>
</html>
""".trimIndent()
}
