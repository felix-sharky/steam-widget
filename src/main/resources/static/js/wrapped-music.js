/*
 * Procedural lo-fi background music for the Wrapped story.
 * Generated live with the Web Audio API (no audio files, so nothing to license or download):
 * a mellow chord loop, bass, soft drums, and vinyl crackle through a warm low-pass filter.
 * Exposes window.WrappedMusic { start, stop, toggle, isMuted, onChange }.
 */
(() => {
    const STORAGE_KEY = 'steamWidgetWrappedMusicMuted';
    const BPM = 74;
    const STEP = 60 / BPM / 2;          // eighth note
    const LOOKAHEAD_MS = 100;
    const SCHEDULE_AHEAD = 0.3;
    const MASTER_GAIN = 0.5;

    const midi = (n) => 440 * Math.pow(2, (n - 69) / 12);
    // Cmaj9 – Am9 – Dm9 – G13 (one bar each, 8 eighth-note steps per bar)
    const CHORDS = [
        { bass: 36, notes: [60, 64, 67, 71, 74] },
        { bass: 33, notes: [57, 60, 64, 67, 71] },
        { bass: 38, notes: [57, 60, 65, 69, 72] },
        { bass: 31, notes: [59, 62, 65, 69, 76] }
    ];
    const MELODY = [76, null, 74, null, 72, null, 71, null, 69, null, null, null, 67, null, 69, null];

    let ctx = null;
    let master = null;
    let timer = null;
    let nextTime = 0;
    let step = 0;
    let running = false;
    let muted = false;
    const listeners = new Set();

    try { muted = localStorage.getItem(STORAGE_KEY) === '1'; } catch (e) { /* ignore */ }

    const emit = () => listeners.forEach((fn) => fn({ muted, running }));

    const noiseBuffer = () => {
        const length = ctx.sampleRate * 2;
        const buffer = ctx.createBuffer(1, length, ctx.sampleRate);
        const data = buffer.getChannelData(0);
        for (let i = 0; i < length; i++) data[i] = Math.random() * 2 - 1;
        return buffer;
    };

    let noise = null;

    const envGain = (time, peak, attack, release) => {
        const g = ctx.createGain();
        g.gain.setValueAtTime(0.0001, time);
        g.gain.exponentialRampToValueAtTime(peak, time + attack);
        g.gain.exponentialRampToValueAtTime(0.0001, time + attack + release);
        return g;
    };

    const playTone = (freq, time, duration, peak, type, dest) => {
        const osc = ctx.createOscillator();
        osc.type = type;
        osc.frequency.value = freq;
        osc.detune.value = (Math.random() - 0.5) * 12; // slight tape wobble
        const g = envGain(time, peak, 0.03, duration);
        osc.connect(g).connect(dest);
        osc.start(time);
        osc.stop(time + duration + 0.1);
    };

    const playKick = (time) => {
        const osc = ctx.createOscillator();
        osc.frequency.setValueAtTime(120, time);
        osc.frequency.exponentialRampToValueAtTime(42, time + 0.18);
        const g = envGain(time, 0.9, 0.005, 0.28);
        osc.connect(g).connect(master);
        osc.start(time);
        osc.stop(time + 0.4);
    };

    const playNoiseHit = (time, { freq, q, peak, release, type }) => {
        const src = ctx.createBufferSource();
        src.buffer = noise;
        src.loopStart = Math.random();
        const filter = ctx.createBiquadFilter();
        filter.type = type;
        filter.frequency.value = freq;
        filter.Q.value = q;
        const g = envGain(time, peak, 0.002, release);
        src.connect(filter).connect(g).connect(master);
        src.start(time, Math.random());
        src.stop(time + release + 0.1);
    };

    const scheduleStep = (s, time) => {
        const barStep = s % 8;
        const chord = CHORDS[Math.floor(s / 8) % CHORDS.length];

        if (barStep === 0) {
            chord.notes.forEach((n, i) => playTone(midi(n), time + i * 0.012, STEP * 7, 0.07, 'triangle', chordBus));
            playTone(midi(chord.bass), time, STEP * 3.5, 0.28, 'sine', master);
        }
        if (barStep === 3 || barStep === 6) {
            playTone(midi(chord.bass + 12), time, STEP * 1.5, 0.12, 'sine', master);
        }
        if (barStep === 0 || barStep === 5) playKick(time);
        if (barStep === 2 || barStep === 6) {
            playNoiseHit(time, { freq: 1800, q: 0.7, peak: 0.16, release: 0.18, type: 'bandpass' });
        }
        // Slightly swung, quiet hats
        if (barStep % 2 === 1 || barStep === 4) {
            playNoiseHit(time + (barStep % 2 ? STEP * 0.12 : 0), { freq: 7500, q: 0.5, peak: 0.035, release: 0.05, type: 'highpass' });
        }
        const melodyNote = MELODY[s % MELODY.length];
        if (melodyNote && Math.floor(s / 16) % 2 === 1) {
            playTone(midi(melodyNote), time, STEP * 2.2, 0.06, 'sine', chordBus);
        }
    };

    let chordBus = null;

    const tick = () => {
        if (ctx.state !== 'running' && !document.hidden) {
            ctx.resume().catch(() => {});
            return;
        }
        while (nextTime < ctx.currentTime + SCHEDULE_AHEAD) {
            scheduleStep(step, nextTime);
            step = (step + 1) % (8 * CHORDS.length * 4);
            nextTime += STEP;
        }
    };

    const build = () => {
        ctx = new (window.AudioContext || window.webkitAudioContext)();
        noise = noiseBuffer();

        master = ctx.createGain();
        master.gain.value = 0;
        const warm = ctx.createBiquadFilter();
        warm.type = 'lowpass';
        warm.frequency.value = 2600;
        master.connect(warm).connect(ctx.destination);

        // Chords/melody get a little echo for width.
        chordBus = ctx.createGain();
        const delay = ctx.createDelay(1);
        delay.delayTime.value = STEP * 3;
        const feedback = ctx.createGain();
        feedback.gain.value = 0.3;
        chordBus.connect(master);
        chordBus.connect(delay);
        delay.connect(feedback).connect(delay);
        delay.connect(master);

        // Vinyl crackle: constant faint noise plus occasional pops.
        const crackle = ctx.createBufferSource();
        crackle.buffer = noise;
        crackle.loop = true;
        const crackleFilter = ctx.createBiquadFilter();
        crackleFilter.type = 'highpass';
        crackleFilter.frequency.value = 5000;
        const crackleGain = ctx.createGain();
        crackleGain.gain.value = 0.012;
        crackle.connect(crackleFilter).connect(crackleGain).connect(master);
        crackle.start();
    };

    const fadeTo = (value, seconds = 1.2) => {
        if (!master) return;
        const now = ctx.currentTime;
        master.gain.cancelScheduledValues(now);
        master.gain.setValueAtTime(master.gain.value, now);
        master.gain.linearRampToValueAtTime(value, now + seconds);
    };

    // iOS Safari only lets audio start from inside a real user gesture (touchend/click, not
    // pointerdown), and by default Web Audio is silenced by the ringer switch. So on the first
    // gesture we create the context, play a silent buffer, mark the audio session as "playback",
    // and loop a silent <audio> element (the reliable way to bypass the mute switch on iOS).
    let silentEl = null;
    const SILENT_WAV = 'data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YQAAAAA=';

    const primeAudio = () => {
        try {
            if (navigator.audioSession) navigator.audioSession.type = 'playback';
        } catch (e) { /* unsupported */ }
        if (!ctx) build();
        if (ctx.state !== 'running') ctx.resume().catch(() => {});
        try {
            const buf = ctx.createBuffer(1, 1, 22050);
            const src = ctx.createBufferSource();
            src.buffer = buf;
            src.connect(ctx.destination);
            src.start(0);
        } catch (e) { /* ignore */ }
        if (!silentEl) {
            silentEl = new Audio(SILENT_WAV);
            silentEl.loop = true;
            silentEl.setAttribute('playsinline', '');
            silentEl.volume = 0.01;
        }
        silentEl.play().catch(() => {});
    };

    const start = () => {
        if (running) return;
        running = true;
        if (!ctx) build();
        step = 0;
        nextTime = ctx.currentTime + 0.1;
        timer = setInterval(tick, LOOKAHEAD_MS);
        // Autoplay policy: stays suspended until a user gesture; resumed by unlock() below.
        ctx.resume().catch(() => {});
        if (silentEl && silentEl.paused) silentEl.play().catch(() => {});
        fadeTo(muted ? 0 : MASTER_GAIN);
        emit();
    };

    const stop = () => {
        if (!running) return;
        running = false;
        clearInterval(timer);
        timer = null;
        fadeTo(0, 0.6);
        setTimeout(() => { if (!running && silentEl) silentEl.pause(); }, 700);
        emit();
    };

    const setMuted = (value) => {
        muted = value;
        try { localStorage.setItem(STORAGE_KEY, muted ? '1' : '0'); } catch (e) { /* ignore */ }
        if (running) {
            ctx.resume().catch(() => {});
            fadeTo(muted ? 0 : MASTER_GAIN, 0.5);
        }
        emit();
    };

    // Browsers block audio until a gesture; every tap/click primes (and resumes) the audio
    // context until it is confirmed running. 'touchend'/'click' are what iOS accepts.
    const GESTURES = ['touchend', 'click', 'pointerup', 'keydown'];
    const unlock = () => {
        primeAudio();
        if (ctx && ctx.state === 'running' && (!silentEl || !silentEl.paused)) {
            GESTURES.forEach((evt) => window.removeEventListener(evt, unlock, true));
        }
    };
    GESTURES.forEach((evt) => window.addEventListener(evt, unlock, { capture: true, passive: true }));

    // Don't burn CPU/battery while the tab is in the background.
    document.addEventListener('visibilitychange', () => {
        if (!ctx || !running) return;
        if (document.hidden) {
            ctx.suspend().catch(() => {});
        } else {
            ctx.resume().catch(() => {});
            if (silentEl && silentEl.paused) silentEl.play().catch(() => {});
        }
    });

    window.WrappedMusic = {
        start,
        stop,
        toggle: () => setMuted(!muted),
        isMuted: () => muted,
        onChange: (fn) => { listeners.add(fn); }
    };
})();
