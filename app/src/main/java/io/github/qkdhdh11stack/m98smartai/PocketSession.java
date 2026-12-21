package io.github.qkdhdh11stack.m98smartai;

import static io.github.qkdhdh11stack.m98smartai.PocketMode.*;
import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A single foreground-service owner for a user-enabled M98. No phone microphone. */
final class PocketSession {
    private static final int MIN_POLL_FRAMES = 10;
    interface Host {
        boolean write(int command, int value);
        boolean glassesAudio();
        void state(String status, boolean busy);
        void resetCamera();
        void shutterObserved();
        void cancelTransfer();
        void voiceFinished();
    }
    private final Context context;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final OpusFrameBuffer input = new OpusFrameBuffer();
    private final PocketControls keys = new PocketControls();
    private final GlassesMediaKeys media = new GlassesMediaKeys();
    final GlassesControls.ReplySignals signals = new GlassesControls.ReplySignals();
    private final ExecutorService work = Executors.newFixedThreadPool(2);
    private final AudioManager audio;
    private final PowerManager.WakeLock cpu;
    private final SpeechOutput speech;
    private GeminiClient client;
    private ToneGenerator cue;
    private VoiceEndpointDetector endpoint;
    private volatile int generation;
    private volatile boolean closed;
    private boolean commanded, followUp, checking, finalCheck;
    private int lastFrames;
    private long began, lastStart, lastPhoto;
    private final WatchCommand watch = new WatchCommand();
    private int retrySpeech;
    final ReplyTiming timing = new ReplyTiming();
    // One explicit foreign turn. Only a Korean control turn may execute a command.
    private String nextForeign, hearingForeign;
    private boolean offlineResponse;
    private PocketShot photoTurn;
    // Only non-sensitive outcome labels, never a transcript, image or network name.
    private String photoTransfer = "", photoVoice = "";
    private boolean photoDeferred;
    private long photoFinishedAt = -1L;
    private long photoQuestionAt, photoAnswerAt;
    private boolean waitingForPhotoPlayback;
    private String photoTiming = "";
    String photoNote() {
        if (closed || photoFinishedAt < 0 || now() - photoFinishedAt > 120000L) return "";
        return photoTransfer + (photoVoice.isEmpty() ? "" : "\n" + photoVoice) + photoTiming;
    }
    boolean photoNeedsReview() { return photoDeferred && !photoNote().isEmpty(); }
    private void resetPhotoNote() {
        photoTransfer = photoVoice = "";
        photoDeferred = false;
        photoFinishedAt = -1L;
        photoQuestionAt = photoAnswerAt = -1L;
        waitingForPhotoPlayback = false;
        photoTiming = "";
    }
    boolean waitingForOriginal() { return photoTurn != null; }
    boolean takingPhotoCommand() { return photoTurn != null && phase == HEARING; }
    int phase = IDLE;
    String question = "", answer = "";

    PocketSession(Context context, Host host) {
        this.context = context.getApplicationContext();
        this.host = host;
        audio = context.getSystemService(AudioManager.class);
        PowerManager pm = context.getSystemService(PowerManager.class);
        cpu = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AI안경:dialogue");
        cpu.setReferenceCounted(false);
        client = new GeminiClient(this.context);
        speech = new SpeechOutput(this.context, this::onSpeech);
    }

    private static long now() { return SystemClock.elapsedRealtime(); }
    private boolean valid(int token) { return !closed && token == generation; }
    private boolean listening(int token) { return valid(token) && phase == HEARING; }

    private void hold(long ms) {
        if (cpu.isHeld()) cpu.release();
        cpu.acquire(ms);
    }
    private void release() { if (cpu.isHeld()) cpu.release(); }

    private void state(String label) {
        if (closed) return;
        host.state(label, phase != IDLE);
        PocketMode.changed(this, label);
    }

    boolean mediaReady() { return host.glassesAudio(); }
    void ready() {
        if (phase==IDLE) state(mediaReady() ? READY : GlassesReconnect.AUDIO_WAIT);
    }
    void photoStatus(String label) {
        photoTransfer = label;
        if (phase == IDLE) state(label);
    }
    void event(GlassesControls.Event event) {
        if (closed) return;
        long time = now();
        if (event == GlassesControls.Event.INVOKE && phase == HEARING &&
                (time-lastStart < 600L || takingPhotoCommand())) return;
        PocketControls.Step action = keys.key(event, time, phase != IDLE, phase == HEARING, phase == SPEAKING);
        switch (action) {
            case CAMERA_KEY:
                // The glasses have already fired. Never synthesize a second exposure.
                host.cancelTransfer();
                clear(true);
                watch.clear();
                lastPhoto = time;
                resetPhotoNote();
                if (!prefs(context).getBoolean(PHOTO_AUTO,true)) {
                    host.resetCamera();
                    state("앞버튼 · 안경 촬영");
                    break;
                }
                photoTurn = new PocketShot();
                photoVoice = "설명 요청 미확인";
                host.shutterObserved();
                begin(true,false);
                break;
            case LISTEN: begin(false,false); break;
            case NATIVE_LISTEN: begin(false,true); break;
            case STOP:
                if (phase == HEARING && !followUp) {
                    host.cancelTransfer();
                    inputFailed(event == GlassesControls.Event.CANCEL ?
                            "안경에서 중지 신호를 받았어." : "안경 호출 신호가 다시 들어와서 듣기를 멈췄어.");
                } else stop();
                break;
            case END:
                if (time - lastStart <= 320L) break;
                if (!followUp && commanded && time - began < VoiceEndpointDetector.POLL_MS
                        && input.acceptedCount() == 0) {
                    // An end notification from the previous stream can race the
                    // first packets. Only observe the already requested stream.
                    // A real stop cancels this check and never restarts the mic.
                    final int token = generation;
                    ui.postDelayed(() -> {
                        if (listening(token) && input.acceptedCount() == 0) finishInput(true);
                    }, 300L);
                } else finishInput(true);
                break;
            default: break;
        }
    }

    void phoneButton() {
        if (phase == HEARING) finishInput(false);
        else if (phase == IDLE) begin(false,false);
        else stop();
    }

    void replyControl(byte[] packet) {
        if (closed || phase != SPEAKING) return;
        if (keys.replyTouch(packet,now(),PocketMode.tapEnabled(context)) == PocketControls.Step.INTERRUPT) {
            signals.touchAccepted();
            interrupt();
        } else {
            signals.control(packet);
        }
    }

    private void mediaButton(boolean stopOnly) {
        if (closed || phase != SPEAKING) return;
        PocketControls.Step action = keys.touch(now(), true, stopOnly);
        signals.media(stopOnly,action==PocketControls.Step.NONE);
        if (action == PocketControls.Step.INTERRUPT) interrupt();
        else if (action == PocketControls.Step.STOP) stop();
    }
    void interrupt() {
        if (closed || phase != SPEAKING) return;
        // Invalidate old speech callbacks before opening the next glasses stream.
        clear(false);
        begin(false,false);
    }

    private boolean bluetoothAudio() {
        try {
            if (audio == null || audio.getMode() == AudioManager.MODE_IN_CALL ||
                    audio.getMode() == AudioManager.MODE_IN_COMMUNICATION) return false;
            return mediaReady();
        } catch (RuntimeException ignored) {}
        return false;
    }

    private void begin(boolean next, boolean nativeStream) {
        if (closed || phase != IDLE || !enabled(context)) return;
        followUp = next;
        // The UI belongs to this attempt. Keep the separate prior-sentence
        // buffer until we can tell whether this turn is a watch command.
        if (!next) question = answer = "";
        if (photoTurn == null) host.cancelTransfer();
        if (!bluetoothAudio()) {
            if (nativeStream) host.write(0x56,0);
            inputFailed("안경 미디어 오디오를 연결해 줘.");
            return;
        }
        final int token = ++generation;
        input.clear();
        phase = HEARING;
        endpoint = new VoiceEndpointDetector();
        lastFrames = 0;
        checkedEarlyPhoto = false;
        checking = finalCheck = false;
        commanded = nativeStream;
        lastStart = now();
        hold(photoTurn != null ? PocketShot.CAPTURE_LIMIT_MS + VoiceEndpointDetector.FOLLOW_UP_MS + 2500L :
                next ? VoiceEndpointDetector.FOLLOW_UP_MS + 2500L : 28000L);
        state(hearingForeign!=null ? WatchLanguages.label(hearingForeign)+" 한 문장 듣는 중" :
                photoTurn != null ? "촬영 중 · 지금부터 질문해도 돼." :
                next ? "다음 질문 대기 · " + VoiceEndpointDetector.FOLLOW_UP_LABEL : "안경 음성 신호 기다리는 중");
        if (nativeStream) {
            armInput(token);
        } else if (photoTurn != null) {
            // The physical shutter already has a sound. Do not add a second beep.
            requestInput(token, true);
        } else {
            try {
                if (cue == null) cue = new ToneGenerator(AudioManager.STREAM_MUSIC, 45);
                cue.startTone(ToneGenerator.TONE_PROP_BEEP, 90);
            } catch (RuntimeException ignored) { }
            ui.postDelayed(() -> requestInput(token, !next), 150L);
        }
    }

    private void requestInput(int token, boolean allowRetry) {
        if (!listening(token)) return;
        // Only retry a rejected write. Never duplicate an accepted start or
        // re-open a stream that was stopped while the retry was pending.
        commanded = input.acceptedCount() > 0 || host.write(0x57,0);
        if (commanded) armInput(token);
        else if (allowRetry)
            ui.postDelayed(() -> requestInput(token,false), photoTurn != null ? 350L : 180L);
        else inputFailed("안경 마이크를 열지 못했어.");
    }

    private void inputFailed(String reason) {
        // Silence after a reply or shutter is expected. Preserve that result.
        if (photoTurn != null) photoVoice = reason;
        if (followUp) { idle(READY); return; }
        watch.clear();
        question = reason;
        answer = !mediaReady() ? "휴대폰 블루투스에서 안경의 미디어 오디오 연결을 확인해 줘." :
                "안경 뒷버튼을 한 번 누르고 시작음이 끝나면 다시 말해 줘.";
        idle(reason);
    }

    void packet(byte[] packet) {
        if (closed || phase != HEARING) return;
        boolean first = !followUp && hearingForeign == null && input.acceptedCount() == 0;
        input.offer(packet);
        if (first && input.acceptedCount() > 0) state("안경으로 듣는 중");
    }

    void photoWritten() {
        if (!takingPhotoCommand() || !photoTurn.markWritten(now())) return;
        state("촬영 완료 · ‘이거 뭐야?’ 대기 " + VoiceEndpointDetector.FOLLOW_UP_LABEL);
        // If the microphone is still starting, armInput will install the deadline.
        if (commanded) schedulePhotoDeadline(generation);
    }

    private long photoWait() {
        return photoTurn == null ? 0L :
                photoTurn.remaining(now(), began, VoiceEndpointDetector.FOLLOW_UP_MS);
    }

    private Runnable photoDeadline;
    private boolean checkedEarlyPhoto;
    private void schedulePhotoDeadline(int token) {
        if (photoDeadline != null) ui.removeCallbacks(photoDeadline);
        photoDeadline = () -> deadline(token);
        ui.postDelayed(photoDeadline, photoWait());
    }

    private void armInput(int token) {
        began = now();
        ui.postDelayed(() -> poll(token), VoiceEndpointDetector.POLL_MS);
        if (takingPhotoCommand()) schedulePhotoDeadline(token);
        else if (followUp) ui.postDelayed(() -> deadline(token),VoiceEndpointDetector.FOLLOW_UP_MS);
        ui.postDelayed(() -> {
            if (!listening(token)) return;
            if (endpoint.hasHeardSpeech()) finishInput(false);
            else inputFailed("목소리를 감지하지 못했어.");
        },25000L);
        // Follow-up and shutter sessions already handle missing audio at the deadline.
        if (!followUp) ui.postDelayed(() -> {
            if (!listening(token)) return;
            int frames = input.acceptedCount();
            if (frames == 0) inputFailed("안경 음성 신호 없음");
            else if (frames < MIN_POLL_FRAMES) inputFailed("안경 음성 신호가 도중에 끊겼어.");
        },2600L);
    }

    private void deadline(int token) {
        if (!listening(token) || !followUp || endpoint.hasHeardSpeech()) return;
        if (takingPhotoCommand() && photoWait() > 0) {
            schedulePhotoDeadline(token);
            return;
        }
        long elapsed = now() - began;
        if (!endpoint.shouldExpire(true, elapsed)) {
            ui.postDelayed(() -> deadline(token),VoiceEndpointDetector.FOLLOW_UP_MS - elapsed);
            return;
        }
        finalCheck = true;
        List<byte[]> tail = input.recentFrames(45);
        if (tail.isEmpty()) { inputFailed("안경 음성 신호 없음"); return; }
        work.execute(() -> {
            VoiceEndpointDetector.Window last = measure(tail,800);
            ui.post(() -> {
                if (!listening(token) || !finalCheck) return;
                finalCheck = false;
                if ((last != null && last.speech) || endpoint.hasHeardSpeech()) {
                    if (!endpoint.hasHeardSpeech()) {
                        endpoint.sample(true);
                        onSpeechStarted();
                    }
                    ui.postDelayed(() -> poll(token), VoiceEndpointDetector.POLL_MS);
                } else idle(READY);
            });
        });
        ui.postDelayed(() -> {
            if (listening(token) && finalCheck && !endpoint.hasHeardSpeech()) idle(READY);
        },400L);
    }

    private static VoiceEndpointDetector.Window measure(List<byte[]> frames, int tail) {
        try {
            OpusPcmDecoder.Result a = OpusPcmDecoder.decode(frames);
            return VoiceEndpointDetector.analyze(a.pcm, a.sampleRate, a.channelCount, tail);
        } catch (Exception failure) { return null; }
    }

    private void onSpeechStarted() {
        final int turn = generation;
        final boolean foreign = hearingForeign != null;
        work.execute(() -> {
            if (valid(turn)) Travel.prepareVoice(context,foreign);
        });
        if (followUp) {
            hold(27000L);
            state("안경으로 듣는 중");
        }
    }

    private void endOrWait(int token) {
        // A shutter sound followed by silence can look like a short utterance.
        // Keep the same stream and buffer open, never override explicit stop or MIC_END.
        long left = photoWait();
        if (left <= 0L) { finishInput(false); return; }
        // Try one local, exact command before the deadline. Nothing is sent twice.
        // If this was just the shutter, keep listening with the original buffer.
        if (!checkedEarlyPhoto && left >= 350L) {
            checkedEarlyPhoto = true;
            final List<byte[]> clip = input.snapshot();
            work.execute(() -> {
                try {
                    if (!valid(token)) return;
                    OpusPcmDecoder.Result a = OpusPcmDecoder.decode(clip);
                    if (!VoiceEndpointDetector.containsSpeech(a.pcm,a.sampleRate,a.channelCount,0)
                            || !valid(token)) return;
                    String text = OfflineVoice.recognize(context,a.pcm,a.sampleRate,a.channelCount,"ko");
                    if (!PocketShot.asks(text)) return;
                    ui.post(() -> {
                        if (!listening(token) || !takingPhotoCommand()) return;
                        if (commanded) host.write(0x56,0);
                        commanded = false;
                        input.clear();
                        handle(text,now(),0);
                    });
                } catch (Exception unavailable) {
                    // The normal end-of-speech path still owns this utterance.
                }
            });
        }
        ui.postDelayed(() -> poll(token), Math.min(left, 180L));
    }

    private void poll(int token) {
        if (!listening(token) || checking || finalCheck) return;
        int count = input.acceptedCount();
        if (count < MIN_POLL_FRAMES || count == lastFrames) {
            if (endpoint.hasHeardSpeech() && endpoint.sample(false)) endOrWait(token);
            else ui.postDelayed(() -> poll(token), VoiceEndpointDetector.POLL_MS);
            return;
        }
        lastFrames = count;
        List<byte[]> tail = input.recentFrames(VoiceEndpointDetector.WINDOW_FRAMES);
        checking = true;
        work.execute(() -> {
            VoiceEndpointDetector.Window measured = measure(tail, VoiceEndpointDetector.WINDOW_MS);
            ui.post(() -> {
                if (!listening(token)) return;
                checking = false;
                if (finalCheck) return;
                boolean started = endpoint.hasHeardSpeech();
                if (endpoint.sample(measured)) { endOrWait(token); return; }
                if (!started && endpoint.hasHeardSpeech()) onSpeechStarted();
                ui.postDelayed(() -> poll(token), endpoint.nextPollMs());
            });
        });
    }

    private void finishInput(boolean hardwareEnded) {
        if (phase != HEARING || closed) return;
        final long captureEnd = now();
        if (!hardwareEnded && commanded) host.write(0x56,0);
        commanded = false;
        final List<byte[]> clip = input.snapshot();
        input.clear();
        if (clip.isEmpty()) {
            inputFailed(hardwareEnded ? "음성을 받기 전에 안경에서 녹음이 끝났어." : "안경 음성 신호 없음");
            return;
        }
        final int token = ++generation;
        phase = THINKING;
        state("음성 확인 중");
        final String foreign=hearingForeign;
        hearingForeign=null;
        limit(token, 56000L);
        GeminiClient activeClient = client;
        work.execute(() -> {
            try {
                if (!valid(token)) return;
                OpusPcmDecoder.Result a = OpusPcmDecoder.decode(clip);
                VoiceEndpointDetector.Window measured =
                        VoiceEndpointDetector.analyze(a.pcm,a.sampleRate,a.channelCount,0);
                if (measured == null || !measured.speech) {
                    ui.post(() -> {
                        if (valid(token)) inputFailed(measured == null ?
                                "안경 음성이 너무 짧거나 불완전해." : "목소리를 감지하지 못했어.");
                    });
                    return;
                }
                if (!valid(token)) return;
                if(foreign!=null){
                    String heard=OfflineVoice.recognize(context,a.pcm,a.sampleRate,a.channelCount,foreign);
                    if(!valid(token))return;
                    if(heard.isEmpty()){ui.post(()->{if(valid(token))idle(READY);});return;}
                    Travel.Text translated=Travel.translate(context,activeClient,heard,foreign,"ko",true);
                    ui.post(()->{
                        if(!valid(token))return;
                        question=heard;
                        offlineResponse=true;
                        speak(translated.value);
                    });
                    return;
                }
                String text=Travel.hear(context,activeClient,a);
                ui.post(() -> { if (valid(token)) handle(text,captureEnd,measured.quietMs); });
            } catch (Exception error) {
                ui.post(()->{
                    if(!valid(token))return;
                    if(foreign!=null){offlineResponse=true;speak(Travel.error(error));}
                    else inputFailed("음성을 인식하지 못했어.");
                });
            }
        });
    }

    private void limit(int token, long ms) {
        hold(ms+1500L);
        ui.postDelayed(() -> { if (valid(token)) idle("응답 시간이 지났어."); },ms);
    }

    private void failed(int token, String reason) {
        ui.post(() -> { if (valid(token)) idle(reason); });
    }

    private void handle(String text, long captureEnd, int trailingMs) {
        WakePhrase.Result wake = WakePhrase.parse(DialogueTranscript.clean(text));
        String q = wake.invoked ? DialogueTranscript.clean(wake.command) : wake.command.trim();
        if (photoTurn != null) {
            PocketShot.Result result = photoTurn.decide(q);
            if (result == PocketShot.Result.KEEP) { idle(READY); return; }
            photoVoice = "설명 요청 인식";
            photoQuestionAt = now();
            question = q;
            answer = "";
            phase = PHOTO;
            int token = ++generation;
            state("방금 찍은 원본 확인 중");
            limit(token,PocketShot.DECISION_LIMIT_MS);
            if (result == PocketShot.Result.WAIT) host.voiceFinished();
            else resolve(result);
            return;
        }
        if (wake.invoked && q.isEmpty()) {
            idle(READY);
            begin(true,false);
            return;
        }
        // Never replace the last reply with an empty automatic follow-up. For an
        // explicit attempt, make it clear that the previous answer is not current.
        if (q.isEmpty() || WatchCommand.filler(q)) {
            inputFailed("질문을 알아듣지 못했어.");
            return;
        }
        if (WatchCommand.unclear(q)) {
            watch.clear();
            question = q;
            answer = "보낼 곳을 알아듣지 못해 전송하지 않았어. 문장부터 다시 말하고 끝에 ‘워치로 보내줘’라고 해 줘.";
            idle(READY);
            return;
        }
        String requested=watch.take(q,now());
        boolean sendWatch=requested!=null;
        if (sendWatch && requested.isEmpty()) { speak("먼저 보낼 말을 해 줘."); return; }
        if (!sendWatch && PocketControls.stopWords(q)) { stop(); return; }
        question = sendWatch ? requested : q;
        answer = "";
        if(!sendWatch && TravelPolicy.listen(q)){
            watch.clear();
            String code=prefs(context).getString(WATCH_LANG,"ja");
            if(WatchLanguages.locale(code)==null){idle("통역할 언어를 선택해 줘.");return;}
            nextForeign=code;
            offlineResponse=true;
            speak(WatchLanguages.label(code)+"로 한 문장 말해 줘.");
            return;
        }
        if (!sendWatch && PocketControls.shutterWords(q)) {
            watch.clear();
            idle(READY);
            if (host.write(0x22,0x31)) {
                lastPhoto = now();
                resetPhotoNote();
                host.resetCamera();
                state("안경에 촬영 요청 보냄");
            } else state("촬영 요청 실패");
            return;
        }
        if (!sendWatch && PocketControls.visualWords(q)) {
            watch.clear();
            if (lastPhoto > 0 && now()-lastPhoto < 4500L) { idle("앞 사진 저장 후 다시 말해 줘."); return; }
            if (!prefs(context).getBoolean(PHOTO_AUTO,true)) { idle("주머니 모드에서 사진 설명을 켜 줘."); return; }
            host.resetCamera();
            phase = PHOTO;
            int token = ++generation;
            state("안경으로 사진 확인 중");
            if (!host.write(0x22,0x31)) { idle("안경 촬영 실패"); return; }
            lastPhoto = now();
            resetPhotoNote();
            photoVoice = "음성 촬영";
            photoQuestionAt = now();
            photoTurn = new PocketShot();
            photoTurn.requestDescription();
            host.shutterObserved();
            limit(token,PocketShot.DECISION_LIMIT_MS);
            return;
        }
        if (!sendWatch) watch.remember(q,now());
        final String source = sendWatch ? requested : q;
        final LocalQuery query = sendWatch ? null : LocalQuery.parse(q);
        final String lang = prefs(context).getString(WATCH_LANG,"ja");
        final long translating = now();
        final int token = ++generation;
        limit(token,sendWatch ? 40000L : query!=null ? 35000L : 30000L);
        GeminiClient activeClient = client;
        state(sendWatch ? WatchLanguages.label(lang)+"로 번역 중" :
                query!=null ? "휴대폰 위치 확인 중" : "답변 준비 중");
        work.execute(() -> {
            try {
                if (!valid(token)) return;
                if (sendWatch) {
                    Travel.Text translation = Travel.outbound(context,activeClient,source,lang);
                    String translated=translation.value;
                    ui.post(() -> {
                        if (!valid(token)) return;
                        long sending = now();
                        new WatchSpeechSender(context).speak(translated,lang,(sent,ignored) ->
                                ui.post(() -> {
                                    if (!valid(token)) return;
                                    if (sent) {
                                        WatchTiming.record(captureEnd,trailingMs,translating,sending,now(),
                                                lang,translation.offline,translation.card);
                                        answer = translated;
                                        idle(translation.offline?"Google 번역 · 워치 전송":"워치에 번역 문장 전송");
                                    }
                                    else speak(ignored);
                                }));
                    });
                } else {
                    String local = query!=null ?
                            LocationAnswers.answer(context,query,()->valid(token),true) :
                            OfflineQuickAnswer.answer(q,prefs(context).getInt(DevicePower.PERCENT,-1));
                    if(local==null && (!Travel.online(context,false) || !activeClient.hasKey())){
                        ui.post(()->{
                            if(!valid(token))return;
                            answer="전송 명령을 듣지 못했어. 위 문장이 맞으면 ‘워치로 보내줘’라고 말해 줘.";
                            idle("보낼 말 확인 · ‘워치로 보내줘’");
                            if(enabled(context)&&bluetoothAudio())begin(true,false);
                        });
                        return;
                    }
                    if(!valid(token))return;
                    String response = local == null ? activeClient.ask(q) : local;
                    ui.post(() -> {
                        if (!valid(token)) return;
                        timing.prepare(captureEnd,trailingMs,translating,now(),query==null && local!=null);
                        speak(response);
                    });
                }
            } catch (Exception error) {
                if(sendWatch)ui.post(()->{if(valid(token))speak(Travel.error(error));});
                else failed(token,"답변을 가져오지 못했어.");
            }
        });
    }

    void photoResult(byte[] original, boolean matched) {
        if (closed) return;
        photoDeferred = original == null;
        photoFinishedAt = now();
        if (photoTurn == null) {
            if (phase == IDLE) state(READY);
            return;
        }
        resolve(photoTurn.saved(original,matched));
    }

    private void resolve(PocketShot.Result result) {
        if (photoTurn == null) return;
        if (result == PocketShot.Result.DESCRIBE) {
            byte[] captured = photoTurn.take();
            photoTurn = null;
            if (captured != null) image(captured);
        } else if (result == PocketShot.Result.MISSING) {
            photoTurn.cancel();
            photoTurn = null;
            speak(photoDeferred ? "사진 원본을 받지 못했어." : "방금 찍은 사진인지 확인할 수 없어.");
        }
    }

    private void image(byte[] jpeg) {
        if (closed || phase != PHOTO || photoTurn != null) return; // A physical shutter alone never authorizes a cloud request.
        final int token = ++generation;
        final String prompt = question;
        phase = THINKING;
        state("사진 설명 준비 중");
        limit(token,30000L);
        work.execute(() -> {
            try {
                if (!valid(token)) return;
                String result = new GeminiVisionClient(context).describeOriginal(jpeg,prompt);
                ui.post(() -> {
                    if (!valid(token)) return;
                    photoAnswerAt = now();
                    waitingForPhotoPlayback = true;
                    speak(result);
                });
            } catch (Exception error) { failed(token,"사진 설명을 받지 못했어."); }
        });
    }

    private void speak(String response) {
        if (closed) return;
        if (response == null || response.trim().isEmpty()) { idle(READY); return; }
        answer = response;
        retrySpeech = 0;
        phase = SPEAKING;
        final int token = ++generation;
        limit(token,90000L);
        startSpeech(token);
    }

    private void startSpeech(int token) {
        if (!valid(token) || phase != SPEAKING) return;
        if (!bluetoothAudio()) { idle("안경 미디어 오디오 연결 확인"); return; }
        if (!speech.isReady()) {
            if (++retrySpeech > 16) { idle("한국어 음성 출력 준비 실패"); return; }
            ui.postDelayed(() -> startSpeech(token),180L);
            return;
        }
        RecentActivityStore.record(context,0);
        boolean mediaReady = media.update(context,true,true,this::mediaButton);
        signals.begin(mediaReady);
        state(mediaReady ? "답변 중 · 뒷버튼으로 중지" : "답변 중 · 미디어 제어 준비 실패");
        if(offlineResponse || !Travel.online(context,false))speech.speakInLanguage(answer,java.util.Locale.KOREAN,true);
        else speech.speak(answer);
    }

    private void onSpeech(String status) {
        if (closed || phase != SPEAKING) return;
        if ("AI 음성 재생 시작".equals(status)) {
            keys.playbackStarted();
            long started = now();
            timing.started(started);
            if (waitingForPhotoPlayback && photoQuestionAt >= lastPhoto && photoFinishedAt >= lastPhoto) {
                waitingForPhotoPlayback = false;
                long ready = Math.max(photoQuestionAt,photoFinishedAt);
                photoTiming = String.format(java.util.Locale.KOREA,
                        "\n촬영부터 첫 재생 %.2f초\n질문 확인 %.2f초 · 원본 도착 %.2f초 (촬영 기준)\nAI 설명 %.2f초 · 음성 준비 %.2f초",
                        (started-lastPhoto)/1000d,(photoQuestionAt-lastPhoto)/1000d,
                        (photoFinishedAt-lastPhoto)/1000d,(photoAnswerAt-ready)/1000d,
                        (started-photoAnswerAt)/1000d);
            }
        } else if ("AI 음성 재생 완료".equals(status)) {
            String expected=nextForeign;
            idle(READY);
            if(enabled(context)&&bluetoothAudio()){
                hearingForeign=expected;
                begin(expected==null,false);
            }
        } else if (status.contains("오류") || status.contains("실패") || status.contains("음성팩"))
            idle("안경 음성 출력 확인");
    }

    void stop() {
        watch.clear();
        if (!closed) {
            host.cancelTransfer();
            idle(READY);
        }
    }

    private void idle(String label) {
        if (closed) return;
        clear(true);
        state(label);
    }

    private void clear(boolean sendStop) {
        keys.playbackEnded();
        timing.cancel();
        waitingForPhotoPlayback = false;
        hearingForeign=null;
        nextForeign=null;
        offlineResponse=false;
        ++generation;
        ui.removeCallbacksAndMessages(null);
        photoDeadline = null;
        if (phase == HEARING && commanded && sendStop) host.write(0x56,0);
        if (phase == THINKING && answer.isEmpty()) client = new GeminiClient(context);
        commanded = false;
        phase = IDLE;
        if (photoTurn != null) {
            if (photoFinishedAt < 0L) photoFinishedAt = now();
            photoTurn.cancel();
            photoTurn = null;
            host.cancelTransfer();
        }
        media.close();
        if (speech.hasUtterance()) speech.stop();
        if (cue != null) { cue.release(); cue = null; }
        input.clear();
        release();
    }

    void close() {
        if (closed) return;
        clear(true);
        closed = true;
        speech.close();
        work.shutdownNow();
        watch.clear();
        question = answer = "";
    }
}
