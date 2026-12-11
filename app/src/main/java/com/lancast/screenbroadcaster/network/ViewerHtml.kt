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
      --bg: #05070c;
      --panel: rgba(15, 23, 42, 0.9);
      --border: rgba(148, 163, 184, 0.2);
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
      position: relative;
      display: flex;
      flex-direction: column;
      width: 100%;
      height: 100%;
      background: #000;
    }
    .topbar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      padding: 8px 14px;
      background: var(--panel);
      border-bottom: 1px solid var(--border);
      backdrop-filter: blur(12px);
      z-index: 30;
      flex-wrap: wrap;
      transition: transform 0.22s ease, opacity 0.22s ease;
    }
    .app:fullscreen .topbar {
      position: fixed;
      top: 0;
      left: 0;
      right: 0;
    }
    .app:fullscreen.hud-hidden .topbar {
      transform: translateY(-105%);
      opacity: 0;
      pointer-events: none;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 8px;
      font-weight: 600;
      font-size: 14px;
    }
    .dot {
      width: 9px;
      height: 9px;
      border-radius: 999px;
      background: var(--warn);
      box-shadow: 0 0 10px currentColor;
    }
    .dot.live { background: var(--ok); color: var(--ok); }
    .dot.error { background: var(--err); color: var(--err); }
    .meta {
      display: flex;
      align-items: center;
      gap: 10px;
      font-size: 12px;
      color: var(--muted);
    }
    .controls {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
    }
    button {
      appearance: none;
      border: 1px solid var(--border);
      background: rgba(30, 41, 59, 0.88);
      color: var(--text);
      padding: 6px 10px;
      border-radius: 8px;
      font-size: 12px;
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
    button.active-pill {
      background: rgba(34, 197, 94, 0.22);
      border-color: rgba(34, 197, 94, 0.65);
      color: #bbf7d0;
    }
    .vol-wrap {
      display: flex;
      align-items: center;
      gap: 5px;
      color: var(--muted);
      font-size: 12px;
    }
    .vol-wrap.hidden { display: none; }
    input[type="range"] {
      width: 64px;
      accent-color: var(--accent);
    }
    .stage {
      position: relative;
      flex: 1;
      width: 100%;
      height: 100%;
      display: flex;
      align-items: center;
      justify-content: center;
      overflow: hidden;
      background: #000;
      touch-action: none;
    }
    #stream {
      width: 100%;
      height: 100%;
      object-fit: contain;
      image-rendering: high-quality;
      user-select: none;
      -webkit-user-drag: none;
      transition: transform 0.2s ease, filter 0.2s ease;
    }
    #stream.pic-oled {
      filter: contrast(1.08) saturate(1.16) brightness(1.01);
    }
    #stream.pic-ultra {
      filter: url(#ultraSharp) contrast(1.08) saturate(1.16);
    }
    #stream.cover {
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    #stream.stretch {
      width: 100%;
      height: 100%;
      object-fit: fill;
    }
    #stream.actual {
      width: auto;
      height: auto;
      max-width: none;
      max-height: none;
      object-fit: none;
    }
    #stream.control-ready {
      cursor: crosshair;
    }
    .tap-ripple {
      position: fixed;
      width: 28px;
      height: 28px;
      margin-left: -14px;
      margin-top: -14px;
      border-radius: 999px;
      border: 2px solid var(--accent);
      background: rgba(56, 189, 248, 0.25);
      pointer-events: none;
      z-index: 40;
      animation: rippleOut 0.42s ease-out forwards;
    }
    @keyframes rippleOut {
      from { transform: scale(0.5); opacity: 1; }
      to { transform: scale(1.7); opacity: 0; }
    }
    .remote-dock {
      position: fixed;
      bottom: 14px;
      left: 50%;
      transform: translateX(-50%);
      display: flex;
      align-items: center;
      gap: 6px;
      padding: 7px 10px;
      background: var(--panel);
      border: 1px solid var(--border);
      border-radius: 14px;
      backdrop-filter: blur(12px);
      z-index: 35;
      box-shadow: 0 10px 30px rgba(0, 0, 0, 0.5);
      transition: opacity 0.2s ease, transform 0.2s ease;
      flex-wrap: wrap;
      max-width: 96vw;
    }
    .remote-dock.hidden { display: none; }
    .app:fullscreen.hud-hidden .remote-dock {
      opacity: 0;
      transform: translate(-50%, 140%);
      pointer-events: none;
    }
    .type-box {
      position: fixed;
      bottom: 66px;
      left: 50%;
      transform: translateX(-50%);
      display: flex;
      gap: 6px;
      padding: 8px;
      background: var(--panel);
      border: 1px solid var(--border);
      border-radius: 12px;
      z-index: 36;
      width: min(420px, 92vw);
    }
    .type-box.hidden { display: none; }
    .type-box input {
      flex: 1;
      padding: 7px 10px;
      border-radius: 8px;
      border: 1px solid var(--border);
      background: #020617;
      color: var(--text);
      font-size: 13px;
      outline: none;
    }
    .toast {
      position: fixed;
      top: 56px;
      left: 50%;
      transform: translateX(-50%);
      padding: 7px 14px;
      border-radius: 10px;
      background: rgba(15, 23, 42, 0.94);
      border: 1px solid var(--border);
      font-size: 12px;
      color: var(--text);
      z-index: 45;
      pointer-events: none;
    }
    .toast.hidden { display: none; }
    .overlay {
      position: absolute;
      inset: 0;
      display: flex;
      align-items: center;
      justify-content: center;
      background: rgba(6, 9, 17, 0.86);
      backdrop-filter: blur(8px);
      z-index: 50;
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
  <svg width="0" height="0" style="position:absolute;pointer-events:none;" aria-hidden="true">
    <defs>
      <filter id="ultraSharp">
        <feConvolveMatrix order="3" kernelMatrix="0 -0.22 0 -0.22 1.88 -0.22 0 -0.22 0" preserveAlpha="true" />
      </filter>
    </defs>
  </svg>
  <div class="app" id="appRoot">
    <header class="topbar" id="topbar">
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
        <button id="controlBtn" type="button">Control: Off</button>
        <button id="picBtn" type="button" class="active-pill">Picture: Ultra OLED</button>
        <button id="pauseBtn" type="button">Pause</button>
        <button id="fitBtn" type="button">Fit: Contain</button>
        <button id="rotateBtn" type="button">Rotate: 0&deg;</button>
        <button id="snapBtn" type="button">Snapshot</button>
        <button id="fsBtn" class="primary" type="button">Fullscreen</button>
      </div>
    </header>

    <main class="stage" id="stage">
      <img id="stream" class="pic-ultra" alt="Android Screen Broadcast" draggable="false" />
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

    <div class="remote-dock hidden" id="remoteDock">
      <button type="button" data-nav="back">&#9664; Back</button>
      <button type="button" data-nav="home">&#9679; Home</button>
      <button type="button" data-nav="recents">&#9634; Recents</button>
      <button type="button" data-nav="notifications">Shade</button>
      <button type="button" data-nav="vol_down">Vol -</button>
      <button type="button" data-nav="vol_up">Vol +</button>
      <button type="button" id="typeToggleBtn">Type Text</button>
    </div>

    <form class="type-box hidden" id="typeForm">
      <input id="typeInput" type="text" placeholder="Type text into focused Android field..." autocomplete="off" />
      <button type="submit" class="primary">Send</button>
    </form>

    <div class="toast hidden" id="toast"></div>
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
      const controlBtn = document.getElementById('controlBtn');
      const remoteDock = document.getElementById('remoteDock');
      const typeToggleBtn = document.getElementById('typeToggleBtn');
      const typeForm = document.getElementById('typeForm');
      const typeInput = document.getElementById('typeInput');
      const toastEl = document.getElementById('toast');
      const picBtn = document.getElementById('picBtn');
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

      const fitModes = ['contain', 'cover', 'stretch', 'actual'];
      let fitIndex = 0;
      const picModes = ['ultra', 'oled', 'standard'];
      let picIndex = 0;
      let rotation = 0;
      let paused = false;
      let reconnectTimer = null;
      let authenticated = false;

      let serverAudioEnabled = false;
      let serverRemoteEnabled = false;
      let controlActive = false;
      let serverSampleRate = 44100;
      let soundActive = false;
      let audioCtx = null;
      let gainNode = null;
      let audioWs = null;
      let nextPlayTime = 0;

      let hudTimer = null;
      let toastTimer = null;
      let dragStart = null;
      let lastWheelAt = 0;

      function showToast(msg) {
        toastEl.textContent = msg;
        toastEl.classList.remove('hidden');
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function() {
          toastEl.classList.add('hidden');
        }, 2800);
      }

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

      function updateControlUi() {
        if (!serverRemoteEnabled) {
          controlBtn.className = '';
          controlBtn.textContent = 'Control: Setup';
          streamImg.classList.remove('control-ready');
          remoteDock.classList.add('hidden');
          typeForm.classList.add('hidden');
          return;
        }
        if (controlActive) {
          controlBtn.className = 'active-pill';
          controlBtn.textContent = 'Control: On';
          streamImg.classList.add('control-ready');
          remoteDock.classList.remove('hidden');
        } else {
          controlBtn.className = '';
          controlBtn.textContent = 'Control: Off';
          streamImg.classList.remove('control-ready');
          remoteDock.classList.add('hidden');
          typeForm.classList.add('hidden');
        }
      }

      async function sendControl(payload) {
        try {
          const resp = await fetch('/api/control', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(payload)
          });
          if (!resp.ok && resp.status === 503) {
            showToast('Turn on Remote Control in the phone app first.');
          }
        } catch (err) {
          showToast('Failed to send control command.');
        }
      }

      function clientToNormalized(clientX, clientY) {
        const nw = streamImg.naturalWidth;
        const nh = streamImg.naturalHeight;
        if (!nw || !nh) return null;

        const rect = streamImg.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return null;

        const mode = fitModes[fitIndex];
        const rotatedSwap = rotation === 90 || rotation === 270;
        const effAspect = rotatedSwap ? (nh / nw) : (nw / nh);
        const boxAspect = rect.width / rect.height;

        let imgW = rect.width;
        let imgH = rect.height;
        if (mode === 'contain' || mode === 'actual') {
          if (boxAspect > effAspect) {
            imgH = rect.height;
            imgW = rect.height * effAspect;
          } else {
            imgW = rect.width;
            imgH = rect.width / effAspect;
          }
        } else if (mode === 'cover') {
          if (boxAspect > effAspect) {
            imgW = rect.width;
            imgH = rect.width / effAspect;
          } else {
            imgH = rect.height;
            imgW = rect.height * effAspect;
          }
        }

        const ox = rect.left + (rect.width - imgW) / 2;
        const oy = rect.top + (rect.height - imgH) / 2;
        let u = (clientX - ox) / imgW;
        let v = (clientY - oy) / imgH;

        if (u < 0 || u > 1 || v < 0 || v > 1) return null;

        if (rotation === 90) return { x: v, y: 1 - u };
        if (rotation === 180) return { x: 1 - u, y: 1 - v };
        if (rotation === 270) return { x: 1 - v, y: u };
        return { x: u, y: v };
      }

      function showTapRipple(x, y) {
        const ripple = document.createElement('div');
        ripple.className = 'tap-ripple';
        ripple.style.left = x + 'px';
        ripple.style.top = y + 'px';
        document.body.appendChild(ripple);
        setTimeout(function() { ripple.remove(); }, 450);
      }

      streamImg.addEventListener('pointerdown', function(e) {
        if (!controlActive || !serverRemoteEnabled || e.button !== 0) return;
        const norm = clientToNormalized(e.clientX, e.clientY);
        if (!norm) return;
        dragStart = {
          clientX: e.clientX,
          clientY: e.clientY,
          normX: norm.x,
          normY: norm.y,
          time: Date.now()
        };
      });

      streamImg.addEventListener('pointerup', function(e) {
        if (!dragStart || !controlActive || !serverRemoteEnabled) {
          dragStart = null;
          return;
        }
        const start = dragStart;
        dragStart = null;

        const norm = clientToNormalized(e.clientX, e.clientY);
        if (!norm) return;
        const dx = e.clientX - start.clientX;
        const dy = e.clientY - start.clientY;
        const dist = Math.hypot(dx, dy);

        if (dist < 10) {
          showTapRipple(e.clientX, e.clientY);
          sendControl({ type: 'tap', x: Number(norm.x.toFixed(4)), y: Number(norm.y.toFixed(4)) });
        } else {
          const dur = Math.min(1200, Math.max(80, Date.now() - start.time));
          sendControl({
            type: 'swipe',
            x1: Number(start.normX.toFixed(4)),
            y1: Number(start.normY.toFixed(4)),
            x2: Number(norm.x.toFixed(4)),
            y2: Number(norm.y.toFixed(4)),
            duration: dur
          });
        }
      });

      streamImg.addEventListener('wheel', function(e) {
        if (!controlActive || !serverRemoteEnabled) return;
        e.preventDefault();
        const now = Date.now();
        if (now - lastWheelAt < 130) return;
        lastWheelAt = now;

        const norm = clientToNormalized(e.clientX, e.clientY) || { x: 0.5, y: 0.5 };
        const dir = e.deltaY > 0 ? -0.18 : 0.18;
        const y2 = Math.min(0.95, Math.max(0.05, norm.y + dir));
        sendControl({
          type: 'swipe',
          x1: Number(norm.x.toFixed(4)),
          y1: Number(norm.y.toFixed(4)),
          x2: Number(norm.x.toFixed(4)),
          y2: Number(y2.toFixed(4)),
          duration: 160
        });
      }, { passive: false });

      streamImg.addEventListener('dblclick', function() {
        if (controlActive) return;
        toggleFullscreen();
      });

      controlBtn.addEventListener('click', function() {
        if (!serverRemoteEnabled) {
          showToast('Tap "Enable Remote Control" in the Android app to turn on touch & nav control.');
          return;
        }
        controlActive = !controlActive;
        updateControlUi();
      });

      remoteDock.addEventListener('click', function(e) {
        const btn = e.target.closest('button[data-nav]');
        if (!btn) return;
        sendControl({ type: 'nav', action: btn.getAttribute('data-nav') });
      });

      typeToggleBtn.addEventListener('click', function() {
        typeForm.classList.toggle('hidden');
        if (!typeForm.classList.contains('hidden')) {
          typeInput.focus();
        }
      });

      typeForm.addEventListener('submit', function(e) {
        e.preventDefault();
        const text = typeInput.value;
        if (!text) return;
        sendControl({ type: 'text', text: text, replace: false });
        typeInput.value = '';
      });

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
          soundBtn.className = 'active-pill';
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
        streamImg.classList.remove('cover', 'stretch', 'actual');
        if (mode !== 'contain') streamImg.classList.add(mode);
        const labels = {
          contain: 'Fit: Contain',
          cover: 'Fit: Fill',
          stretch: 'Fit: Stretch',
          actual: 'Fit: 1:1'
        };
        fitBtn.textContent = labels[mode];
      });

      picBtn.addEventListener('click', function() {
        picIndex = (picIndex + 1) % picModes.length;
        const mode = picModes[picIndex];
        streamImg.classList.remove('pic-ultra', 'pic-oled');
        if (mode === 'ultra') {
          streamImg.classList.add('pic-ultra');
          picBtn.className = 'active-pill';
          picBtn.textContent = 'Picture: Ultra OLED';
        } else if (mode === 'oled') {
          streamImg.classList.add('pic-oled');
          picBtn.className = 'active-pill';
          picBtn.textContent = 'Picture: OLED Vivid';
        } else {
          picBtn.className = '';
          picBtn.textContent = 'Picture: Standard';
        }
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

      function scheduleHudHide() {
        clearTimeout(hudTimer);
        appRoot.classList.remove('hud-hidden');
        if (document.fullscreenElement === appRoot) {
          hudTimer = setTimeout(function() {
            if (document.activeElement !== typeInput) {
              appRoot.classList.add('hud-hidden');
            }
          }, 2200);
        }
      }

      function toggleFullscreen() {
        if (!document.fullscreenElement) {
          appRoot.requestFullscreen().catch(function() {});
        } else {
          document.exitFullscreen().catch(function() {});
        }
      }

      fsBtn.addEventListener('click', toggleFullscreen);

      document.addEventListener('fullscreenchange', function() {
        const isFs = document.fullscreenElement === appRoot;
        fsBtn.textContent = isFs ? 'Exit Fullscreen' : 'Fullscreen';
        if (isFs) {
          scheduleHudHide();
          showToast('Move mouse to top or bottom edge for controls · Esc to exit');
        } else {
          clearTimeout(hudTimer);
          appRoot.classList.remove('hud-hidden');
        }
      });

      appRoot.addEventListener('mousemove', function() {
        if (document.fullscreenElement === appRoot) {
          scheduleHudHide();
        }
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

          const nextRemote = Boolean(data.remoteControlEnabled);
          if (nextRemote !== serverRemoteEnabled) {
            serverRemoteEnabled = nextRemote;
            if (nextRemote) controlActive = true;
          }
          updateControlUi();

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
