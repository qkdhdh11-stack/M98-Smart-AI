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
        void shutterObserved(boolean frontButton);
        void cancelTransfer();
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
    private ShortRecognition.Preview preview;
    private boolean attemptedPreview;
    private void discardPreview(){
        if(preview!=null)preview.cancel();
        preview=null;
    }
    private void previewQuestion(int count,VoiceEndpointDetector.Window window){
        if(tapTranslation || hearingForeign!=null || window==null)return;
        if(preview!=null && !preview.matches(count,window.quietMs,window.possibleOnset))discardPreview();
        if(!window.speech || attemptedPreview || !ShortRecognition.Preview.eligible(count,window.quietMs,window.possibleOnset))return;
        attemptedPreview=true;
        List<byte[]> buffered=input.snapshot();
        if(buffered.size()<count)return;
        final List<byte[]> frames=buffered.subList(0,count);
        preview=ShortRecognition.Preview.start(count,()->{
            if(Thread.currentThread().isInterrupted())return null;
            OpusPcmDecoder.Result decoded=OpusPcmDecoder.withPlaybackGain(OpusPcmDecoder.decode(frames),2f);
            return OfflineVoice.shortKorean(context,decoded);
        });
    }
    private volatile int generation;
    private volatile boolean closed;
    private boolean commanded, wakeOnly, checking, finalCheck;
    private int lastFrames;
    private long began, lastStart, lastPhoto;
    private final VoiceEndpointDetector.Start start = new VoiceEndpointDetector.Start();
    private String triggerLabel, earlyNote;
    String captureNote = ""; // Last capture only. No audio or transcript.
    private void describeEnd(String reason) {
        captureNote = String.format(java.util.Locale.KOREA,
                "%s · 수신 약 %.2f초 · %s%s",triggerLabel,input.acceptedCount()*.02,reason,earlyNote);
        captureNote=PocketMode.rememberCapture(context,tapTranslation,captureNote);
    }

    private final WatchCommand watch = new WatchCommand();
    private int retrySpeech;
    private long tapCaptureEnd=-1,tapTranslated;
    private int tapQuiet;
    final ReplyTiming timing = new ReplyTiming();
    // One explicit foreign turn. Only a Korean control turn may execute a command.
    private String nextForeign, hearingForeign;
    private boolean offlineResponse, translatedReply, rearInput, tapTranslation;
    private PocketShot photoTurn;
    private String photoPrompt;
    // Only non-sensitive outcome labels, never a transcript, image or network name.
    private String photoTransfer = "", photoLabel = "";
    private boolean photoDeferred, photoMismatch, bluetoothPhoto;
    private long photoFinishedAt = -1L;
    private long photoAnswerAt;
    private boolean waitingForPhotoPlayback;
    private String photoTiming = "";
    String photoNote() {
        if (closed || photoFinishedAt < 0 || now() - photoFinishedAt > 120000L) return "";
        return photoTransfer + (photoLabel.isEmpty() ? "" : "\n" + photoLabel) + photoTiming;
    }
    boolean photoNeedsReview() { return photoDeferred && !photoNote().isEmpty(); }
    private void resetPhotoNote() {
        photoTransfer = photoLabel = "";
        photoDeferred = photoMismatch = bluetoothPhoto = false;
        photoFinishedAt = -1L;
        photoAnswerAt = -1L;
        waitingForPhotoPlayback = false;
        photoTiming = "";
    }
    boolean waitingForPhoto() { return photoTurn != null; }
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
        if (phase == IDLE || phase == PHOTO) state(label);
    }
    void event(GlassesControls.Event event) {
        if (closed) return;
        long time = now();
        if (event == GlassesControls.Event.INVOKE && phase == HEARING &&
                time-lastStart < 600L) return;
        PocketControls.Step action = keys.key(event, time, phase != IDLE, phase == HEARING, phase == SPEAKING);
        switch (action) {
            case CAMERA_KEY:
                // The glasses have already fired. Never synthesize a second exposure.
                host.cancelTransfer();
                clear(true);
                watch.clear();
                if (!prefs(context).getBoolean(PHOTO_AUTO,true)) {
                    resetPhotoNote();
                    host.resetCamera();
                    state("앞버튼 · 안경 촬영");
                    break;
                }
                describeCapture(time, PocketShot.PROMPT, true, false);
                break;
            case LISTEN:
                begin(false,false,"뒷버튼",true,true);
                break;
            case NATIVE_LISTEN: begin(false,true,"음성 호출",false); break;
            case STOP:
                if (phase == HEARING && !wakeOnly) {
                    host.cancelTransfer();
                    inputFailed(event == GlassesControls.Event.CANCEL ?
                            "안경에서 중지 신호를 받았어." : "안경 호출 신호가 다시 들어와서 듣기를 멈췄어.");
                } else stop();
                break;
            case END:
                if (!commanded && input.acceptedCount()==0) break;
                // A touch turn can receive END before the last audio packets.
                // Let the same stream settle, without starting another recording.
                if (!tapTranslation && !start.early(time,lastStart,input.acceptedCount())) {
                    finishInput(true,"안경 종료 신호");
                } else if (start.defer(input.acceptedCount())) {
                    final int token=generation;
                    ui.postDelayed(() -> settleEnd(token,true),VoiceEndpointDetector.Start.SETTLE_MS);
                }
                break;
            default: break;
        }
    }

    private void settleEnd(int token,boolean checkTail) {
        if (!listening(token)) return;
        int frames=input.acceptedCount();
        if(checkTail && start.draining(frames)) {
            ui.postDelayed(() -> settleEnd(token,false),160L);
            return;
        }
        if (start.continued(frames)) {
            earlyNote=tapTranslation?" · 종료 신호 뒤 수신 계속":earlyNote+" · 초기 종료 후 수신 계속";
            return;
        }
        // Only the initial button request can recover, without a new cue,
        // timer or session. Cancel/stop/disconnect invalidates the token.
        if (start.canResume(frames,now()-lastStart) && enabled(context) &&
                bluetoothAudio() && host.write(0x57,0)) {
            earlyNote+=" · 초기 끊김 재요청";
            ui.postDelayed(() -> {
                if (listening(token) && input.acceptedCount()==frames)
                    finishInput(false,"재요청 후 수신 끊김");
            },1200L);
            return;
        }
        finishInput(true,tapTranslation?"안경 종료 신호":"안경 초기 종료 신호");
    }

    void phoneButton() {
        if (phase == HEARING) finishInput(false,"직접 종료");
        else if (phase == IDLE) begin(false,false,"휴대폰 버튼",true);
        else stop();
    }

    void replyControl(byte[] packet) {
        if(closed)return;
        if(phase==SPEAKING){ signals.control(packet); return; }
        // In a crowd the next voice may overlap the end. Accept only a separate
        // tap during the same opted-in translation, never start a second turn.
        if(phase==HEARING && tapTranslation && enabled(context) && input.acceptedCount()>=50
                && keys.finishTap(packet,now(),PocketMode.tapEnabled(context))){
            finishInput(false,"터치로 듣기 완료");
            return;
        }
        if(phase!=IDLE || !GlassesControls.fcCandidate(packet) || !enabled(context) ||
                !bluetoothAudio() || keys.interpretationTap(packet,now(),PocketMode.tapEnabled(context),
                true)!=PocketControls.Step.INTERPRET)return;
        // Let a simultaneous camera or physical key take priority.
        final int token=generation;
        ui.postDelayed(()->{
            if(!valid(token) || phase!=IDLE || !enabled(context) ||
                    !PocketMode.tapEnabled(context) || !bluetoothAudio())return;
            tapTranslation=true;
            begin(false,false,"터치 통역",true,true);
        },220L);
    }

    private void mediaButton(boolean stopOnly) {
        if (closed || phase != SPEAKING) return;
        PocketControls.Step action = keys.touch(now(), true, stopOnly);
        signals.media(stopOnly,action==PocketControls.Step.NONE);
        if (action == PocketControls.Step.STOP) stop();
    }
    void interrupt() {
        if (closed || phase != SPEAKING) return;
        // Invalidate old speech callbacks before opening the next glasses stream.
        clear(false);
        begin(false,false,"끼어들기",false);
    }

    private boolean bluetoothAudio() {
        try {
            if (audio == null || audio.getMode() == AudioManager.MODE_IN_CALL ||
                    audio.getMode() == AudioManager.MODE_IN_COMMUNICATION) return false;
            return mediaReady();
        } catch (RuntimeException ignored) {}
        return false;
    }

    private void begin(boolean next, boolean nativeStream, String trigger, boolean manual) {
        begin(next,nativeStream,trigger,manual,false);
    }

    private void begin(boolean next, boolean nativeStream, String trigger, boolean manual, boolean rear) {
        if (closed || phase != IDLE || !enabled(context)) return;
        discardPreview();attemptedPreview=false;
        rearInput=rear;
        wakeOnly = next;
        triggerLabel=trigger;
        earlyNote="";
        captureNote="";
        start.reset(manual);
        // The UI belongs to this attempt. Keep the separate prior-sentence
        // buffer until we can tell whether this turn is a watch command.
        if (!next) question = answer = "";
        host.cancelTransfer();
        if (!bluetoothAudio()) {
            if (nativeStream) host.write(0x56,0);
            inputFailed("안경 미디어 오디오를 연결해 줘.");
            return;
        }
        final int token = ++generation;
        input.startQuestion();
        phase = HEARING;
        endpoint = tapTranslation ? VoiceEndpointDetector.touchInterpretation() : new VoiceEndpointDetector(rear);
        lastFrames = 0;
        checking = finalCheck = false;
        commanded = nativeStream;
        lastStart = now();
        hold(next ? VoiceEndpointDetector.FOLLOW_UP_MS + 2500L : 28000L);
        state(hearingForeign!=null ? WatchLanguages.label(hearingForeign)+" 한 문장 듣는 중" :
                next ? "질문을 듣고 있어." : "안경 음성 신호 기다리는 중");
        if (nativeStream) {
            armInput(token);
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
        // Start only once here. A confirmed early END is handled by settleEnd.
        commanded = input.acceptedCount() > 0 || host.write(0x57,0);
        if (commanded) armInput(token);
        else if (allowRetry)
            ui.postDelayed(() -> requestInput(token,false), 180L);
        else inputFailed("안경 마이크를 열지 못했어.");
    }

    private void inputFailed(String reason) {
        if(phase==HEARING && captureNote.isEmpty())describeEnd(reason);
        else if(phase==THINKING && !captureNote.isEmpty())captureNote+="\n"+reason;
        if (wakeOnly) { idle(READY); return; }
        watch.clear();
        question = reason;
        answer = !mediaReady() ? "휴대폰 블루투스에서 안경의 미디어 오디오 연결을 확인해 줘." :
                tapTranslation ? "다시 한 번 터치한 후 상대방이 말해 주세요." :
                "안경 뒷버튼을 한 번 누르고 시작음이 끝나면 다시 말해 줘.";
        idle(reason);
    }

    void packet(byte[] packet) {
        if (closed || phase != HEARING) return;
        boolean first = !wakeOnly && hearingForeign == null && input.acceptedCount() == 0;
        if (input.offer(packet)) start.packet(now());
        if (first && input.acceptedCount() > 0) state(tapTranslation?"터치 통역 · 안경으로 듣는 중":"안경으로 듣는 중");
    }

    private void armInput(int token) {
        began = now();
        if(rearInput)ui.postDelayed(()->{
            if(!listening(token))return;
            int before=input.acceptedCount();
            ui.postDelayed(()->{
                if(!listening(token) || !enabled(context) || !bluetoothAudio())return;
                if(start.stalled(before,input.acceptedCount(),now()-lastStart)){
                    if(!host.write(0x57,0)){inputFailed("안경 마이크를 열지 못했어.");return;}
                    earlyNote+=" · 초기 수신 정지 재요청";
                    ui.postDelayed(()->{
                        if(listening(token) && input.acceptedCount()==before)
                            inputFailed("안경 음성 신호가 도중에 끊겼어.");
                    },1200L);
                }
            },420L);
        },820L);
        ui.postDelayed(() -> poll(token), VoiceEndpointDetector.POLL_MS);
        if (wakeOnly) ui.postDelayed(() -> deadline(token),VoiceEndpointDetector.FOLLOW_UP_MS);
        ui.postDelayed(() -> {
            if (!listening(token)) return;
            if (endpoint.hasHeardSpeech()) finishInput(false,"25초 제한");
            else inputFailed("목소리를 감지하지 못했어.");
        },25000L);
        // A bare wake phrase has a shorter deadline for the first question.
        if (!wakeOnly) ui.postDelayed(() -> {
            if (!listening(token)) return;
            int frames = input.acceptedCount();
            if (frames == 0) inputFailed("안경 음성 신호 없음");
            else if (frames < MIN_POLL_FRAMES) inputFailed("안경 음성 신호가 도중에 끊겼어.");
        },2600L);
    }

    private void deadline(int token) {
        if (!listening(token) || !wakeOnly || endpoint.hasHeardSpeech()) return;
        long elapsed = now() - began;
        if (!endpoint.shouldExpire(true, elapsed)) {
            ui.postDelayed(() -> deadline(token),VoiceEndpointDetector.FOLLOW_UP_MS - elapsed);
            return;
        }
        finalCheck = true;
        int framesAtDeadline=input.acceptedCount();
        List<byte[]> tail = input.recentFrames(45);
        if (tail.isEmpty()) { inputFailed("안경 음성 신호 없음"); return; }
        work.execute(() -> {
            VoiceEndpointDetector.Window last = measure(tail,800,Math.max(0,framesAtDeadline-tail.size())*20,false,false);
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

    private static VoiceEndpointDetector.Window measure(List<byte[]> frames, int tail, int offsetMs,boolean boost,boolean filterHum) {
        try {
            OpusPcmDecoder.Result a = OpusPcmDecoder.decode(frames);
            if(boost)a=OpusPcmDecoder.withPlaybackGain(a,2f);
            return VoiceEndpointDetector.analyze(a.pcm, a.sampleRate, a.channelCount, tail, offsetMs,filterHum);
        } catch (Exception failure) { return null; }
    }

    private void onSpeechStarted() {
        final int turn = generation;
        work.execute(() -> {
            if (valid(turn)) Travel.prepareVoice(context,true);
        });
        if (wakeOnly) {
            hold(27000L);
            state(tapTranslation?"터치 통역 · 안경으로 듣는 중":"안경으로 듣는 중");
        }
    }

    private void poll(int token) {
        if (!listening(token) || checking || finalCheck) return;
        int count = input.acceptedCount();
        if (count < MIN_POLL_FRAMES || count == lastFrames) {
            if (endpoint.hasHeardSpeech() && endpoint.sample(false)) finishInput(false,"음성 수신 끊김");
            else ui.postDelayed(() -> poll(token), VoiceEndpointDetector.POLL_MS);
            return;
        }
        lastFrames = count;
        int windowFrames=endpoint.windowFrames();
        List<byte[]> tail = input.recentFrames(windowFrames);
        checking = true;
        final boolean boost=rearInput;
        work.execute(() -> {
            VoiceEndpointDetector.Window measured = measure(tail, windowFrames*20, (count-tail.size())*20,boost,true);
            ui.post(() -> {
                if (!listening(token)) return;
                checking = false;
                if (finalCheck) return;
                boolean started = endpoint.hasHeardSpeech();
                if (endpoint.sampleClip(measured,count,input.acceptedCount())) {
                    finishInput(false,tapTranslation ? String.format(java.util.Locale.KOREA,
                            measured.steadyTail?"말끝 감지 · 일정한 배경음 %.2f초":"말끝 감지 · 무음 약 %.2f초",
                            measured.quietMs/1000.0) : "말끝 감지");
                    return;
                }
                if (!started && endpoint.hasHeardSpeech()) onSpeechStarted();
                if(endpoint.hasHeardSpeech())previewQuestion(count,measured);
                ui.postDelayed(() -> poll(token), endpoint.nextPollMs());
            });
        });
    }

    private void finishInput(boolean hardwareEnded,String reason) {
        if (phase != HEARING || closed) return;
        describeEnd(reason);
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
        final boolean rear=rearInput, translateOnly=tapTranslation;
        final ShortRecognition.Preview early=preview;
        final String foreign=hearingForeign;
        hearingForeign=null;
        limit(token, 56000L);
        GeminiClient activeClient = client;
        work.execute(() -> {
            try {
                if (!valid(token)) return;
                OpusPcmDecoder.Result a = OpusPcmDecoder.decode(clip);
                if(rear)a=OpusPcmDecoder.withPlaybackGain(a,2f);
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
                        translatedReply=true;
                        question=heard;
                        offlineResponse=true;
                        InterpretationHistory.add(context,"안경 · 통역",heard,"한국어",translated.value);
                        speak(translated.value);
                    });
                    return;
                }
                if(translateOnly){
                    RearTurn result=Travel.interpretTouch(context,activeClient,a,()->valid(token));
                    ui.post(()->{
                        if(!valid(token))return;
                        if(result.source.isEmpty()){inputFailed("통역할 말을 알아듣지 못했어.");return;}
                        if(!result.translated()){
                            question=result.source;
                            answer="터치는 외국어 통역용이에요. AI 질문은 뒷버튼을 눌러 주세요.";
                            idle("터치 통역 · 한국어 감지");
                            return;
                        }
                        watch.clear();
                        question=result.source;
                        translatedReply=true;
                        offlineResponse=result.local;
                        tapCaptureEnd=captureEnd;
                        tapTranslated=now();
                        tapQuiet=measured.quietMs;
                        InterpretationHistory.add(context,"안경 · 터치",result.source,"한국어",result.translation);
                        speak(result.translation);
                    });
                    return;
                }
                {
                    boolean same=early!=null && early.matches(clip.size(),measured.quietMs,measured.possibleOnset);
                    if(early!=null && !same)early.cancel();
                    RearTurn result;
                    try{result=Travel.rear(context,activeClient,a,()->valid(token),same?early:null);}
                    finally{if(early!=null)early.cancel();}
                    ui.post(()->{
                        if(!valid(token))return;
                        if(result.source.isEmpty() || result.translated()){
                            inputFailed("한국어 질문을 알아듣지 못했어. 외국어 통역은 안경을 터치해 줘.");
                            return;
                        }
                        timing.recognition(result.recognition);
                        handle(result.source,captureEnd,measured.quietMs,result.draft);
                    });
                }
            } catch (Exception error) {
                ui.post(()->{
                    if(!valid(token))return;
                    if(foreign!=null){offlineResponse=true;speak(Travel.error(error));}
                    else if(rear && error instanceof java.io.IOException)inputFailed(Travel.error(error));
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

    private void handle(String text, long captureEnd, int trailingMs, String draft) {
        WakePhrase.Result wake = WakePhrase.parse(DialogueTranscript.clean(text));
        String q = wake.invoked ? DialogueTranscript.clean(wake.command) : wake.command.trim();
        if (wake.invoked && q.isEmpty()) {
            idle(READY);
            begin(true,false,"호출 후 질문",false);
            return;
        }
        if (q.isEmpty() || WatchCommand.filler(q)) {
            inputFailed("질문을 알아듣지 못했어.");
            return;
        }
        if (WatchCommand.unclear(q)) {
            watch.clear();
            question = q;
            speak(WatchCommand.RETRY);
            return;
        }
        String requested=watch.take(q,now());
        boolean sendWatch=requested!=null;
        if (sendWatch && requested.isEmpty()) { speak("먼저 보낼 말을 해 줘."); return; }
        if (!sendWatch && PocketControls.stopWords(q)) { stop(); return; }
        final String lang = prefs(context).getString(WATCH_LANG,"ja");
        final String source = sendWatch ? WatchCommand.spokenSource(requested,lang) : q;
        question = source;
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
        boolean quick = PocketControls.previewWords(q);
        boolean shutter = PocketControls.shutterWords(q) || quick;
        if (!sendWatch && (shutter || PocketControls.visualWords(q))) {
            watch.clear();
            if (lastPhoto > 0 && now()-lastPhoto < 4500L) { idle("앞 사진 처리 후 다시 말해 줘."); return; }
            boolean auto = prefs(context).getBoolean(PHOTO_AUTO,true);
            if (!auto && !shutter) { idle("주머니 모드에서 사진 설명을 켜 줘."); return; }
            host.resetCamera();
            if (!host.write(0x22,0x31)) { idle("안경 촬영 실패"); return; }
            if (auto) describeCapture(now(), shutter ? PocketShot.PROMPT : q, quick, true);
            else {
                lastPhoto = now();
                resetPhotoNote();
                idle("안경에 촬영 요청 보냄");
            }
            return;
        }
        if (!sendWatch) watch.remember(q,now());
        final LocalQuery query = sendWatch ? null : LocalQuery.parse(q);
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
                                        idle(translation.offline?"Google 번역 · 워치 수신 확인":"워치 수신 확인");
                                    }
                                    else speak(ignored);
                                }));
                    });
                } else {
                    String local = query!=null ?
                            LocationAnswers.answer(context,query,()->valid(token),true) :
                            OfflineQuickAnswer.answer(q,prefs(context).getInt(DevicePower.PERCENT,-1));
                    // No watch command matched. Keep the transcript and give feedback
                    // through the same speaker path as a local clock answer.
                    if(local==null){
                        boolean online=Travel.online(context,false);
                        if(!online || !activeClient.hasKey()){
                            ui.post(()->{
                                if(!valid(token))return;
                                offlineResponse=!online;
                                timing.prepare(captureEnd,trailingMs,translating,now(),true);
                                speak(online ? "AI 답변을 받으려면 앱에서 API 키를 확인해 줘." :
                                        "오프라인에서 이 질문에 답하지 못했어.");
                            });
                            return;
                        }
                    }
                    if(!valid(token))return;
                    String response = local == null ? activeClient.answerOrAsk(q,draft) : local;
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

    // Called after a physical shutter or an accepted camera command. Never
    // send a second shutter, start a microphone or wait for a spoken request.
    private void describeCapture(long at, String prompt, boolean previewOnly, boolean voice) {
        resetPhotoNote();
        lastPhoto = at;
        bluetoothPhoto=previewOnly;
        photoLabel=previewOnly ? (voice?"음성 촬영 · 블루투스 미리보기":"앞버튼 · 블루투스 자동 설명") : "음성 촬영 · 자동 설명";
        question=photoLabel;
        photoPrompt = prompt;
        answer = "";
        phase = PHOTO;
        int token = ++generation;
        photoTurn = PocketShot.forCapture();
        state(previewOnly?"블루투스 미리보기 받는 중":"방금 찍은 원본 확인 중");
        limit(token, PocketShot.DECISION_LIMIT_MS);
        host.shutterObserved(previewOnly);
    }

    void photoResult(byte[] original, boolean matched) {
        if (closed || phase != PHOTO || photoTurn == null) return;
        photoMismatch = original != null && !matched;
        photoDeferred = original == null || photoMismatch;
        photoFinishedAt = now();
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
            speak(PocketShot.failureSpeech(photoTransfer,photoMismatch));
        }
    }

    private void image(byte[] jpeg) {
        if (closed || phase != PHOTO || photoTurn != null) return;
        final int token = ++generation;
        final String prompt = photoPrompt;
        final boolean bluetooth=bluetoothPhoto;
        phase = THINKING;
        state("사진 설명 준비 중");
        limit(token,30000L);
        work.execute(() -> {
            try {
                if (!valid(token)) return;
                GeminiVisionClient vision=new GeminiVisionClient(context);
                String result=bluetooth?vision.describePreview(jpeg,prompt):vision.describeOriginal(jpeg,prompt);
                ui.post(() -> {
                    if (!valid(token)) return;
                    photoAnswerAt = now();
                    waitingForPhotoPlayback = true;
                    speak(result);
                });
            } catch (Exception error) {
                ui.post(() -> {
                    if (valid(token)) speak("사진은 받았지만 설명을 가져오지 못했어.");
                });
            }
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
        if(translatedReply)speech.interpret(answer,java.util.Locale.KOREAN,
                offlineResponse || !Travel.online(context,false),true);
        else if(offlineResponse || !Travel.online(context,false))speech.speakInLanguage(answer,java.util.Locale.KOREAN,true);
        else speech.speak(answer);
    }

    private void onSpeech(String status) {
        if (closed || phase != SPEAKING) return;
        if ("AI 음성 재생 시작".equals(status)) {
            long started = now();
            timing.started(started);
            if(tapTranslation && tapCaptureEnd>=0){
                String detail=ReplyTiming.translation(tapCaptureEnd,tapQuiet,tapTranslated,started,offlineResponse);
                captureNote=PocketMode.appendTouchTiming(context,captureNote,detail);
                tapCaptureEnd=-1;
            }
            if (waitingForPhotoPlayback && photoFinishedAt >= lastPhoto) {
                waitingForPhotoPlayback = false;
                photoTiming = String.format(java.util.Locale.KOREA,
                        "\n촬영부터 첫 재생 %.2f초\n%s 도착 %.2f초 · AI 설명 %.2f초 · 음성 준비 %.2f초",
                        (started-lastPhoto)/1000d,bluetoothPhoto?"블루투스 사진":"원본",(photoFinishedAt-lastPhoto)/1000d,
                        (photoAnswerAt-photoFinishedAt)/1000d,
                        (started-photoAnswerAt)/1000d);
            }
        } else if ("AI 음성 재생 완료".equals(status)) {
            String expected=nextForeign;
            idle(READY);
            // Only an explicit one-sentence interpretation prompt needs input.
            if(expected!=null && enabled(context) && bluetoothAudio()){
                hearingForeign=expected;
                begin(false,false,"통역",false);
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
        discardPreview();
        timing.cancel();
        tapCaptureEnd=-1;
        waitingForPhotoPlayback = false;
        hearingForeign=null;
        nextForeign=null;
        photoPrompt=null;
        translatedReply=rearInput=tapTranslation=false;
        offlineResponse=false;
        ++generation;
        ui.removeCallbacksAndMessages(null);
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
