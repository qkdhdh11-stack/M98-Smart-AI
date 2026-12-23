package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import android.provider.Settings;
import android.provider.MediaStore;
import android.content.ContentValues;
import android.os.Environment;
import android.widget.Toast;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.WindowManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.CheckBox;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.text.InputType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

/**
 * v0.2: Explicit user-initiated BLE controls and offline speech playback test.
 * No firmware update, factory-reset commands, persistent microphone,
 * internet service or audio recording.
 */
public class MainActivity extends Activity {
    private static final UUID CONTROL_SERVICE = uuid("AA12");
    private static final UUID WRITE_CHAR = uuid("AA13");
    private static final UUID AUDIO_NOTIFY = uuid("AA14");
    private static final UUID PHOTO_NOTIFY = uuid("AA15");
    private static final UUID CCCD = uuid("2902");

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<BluetoothGattDescriptor> pendingNotifications = new ArrayDeque<>();
    private final ArrayList<BluetoothDevice> pairedDevices = new ArrayList<>();
    private volatile BluetoothGatt gatt;
    private BluetoothDevice lastSelectedDevice;
    private CheckBox reconnectToggle;
    private CheckBox keepBackgroundToggle;
    private boolean userRequestedDisconnect = true;
    private int reconnectAttempts = 0;
    private int reconnectGeneration = 0;
    private boolean waitingForRange;
    private int connectionAttemptGeneration = 0;
    private BluetoothGattCharacteristic writeCharacteristic;
    private boolean isConnected;
    private boolean disposed = false;
    private boolean appForeground = false;
    private int audioPackets = 0;
    private volatile int lastGlassesBattery = -1;
    private final OpusFrameBuffer opusFrames = new OpusFrameBuffer();
    private int photoPackets = 0;
    private final BleJpegAssembler photoAssembler = new BleJpegAssembler();
    private GlassesPhotoLibrary photoLibrary;
    private LinearLayout photoLibraryList;
    private TextView photoLibraryStatus;

    private boolean glassesSelection, bluetoothSelection;
    private String voicePhotoQuestion;
    private AlertDialog glassesChooser;
    private static final int PHOTO_PICK_REQUEST = 1901;
    private ImageView photoPreview;
    private TextView photoStatus;
    private TextView photoAnswerView;
    private Button photoAnalyzeButton;
    private volatile byte[] selectedJpeg;
    private boolean voicePhotoPending;
    private boolean conversationInterpretMode;
    private boolean broadcastInterpretMode;
    private Button broadcastModeButton;
    private TextView conversationHistoryView;
    private ScrollView conversationHistoryScroll;
    private EditText interpretationSourceView;
    private final TypedTranslation typed = new TypedTranslation();
    private final Runnable translateDraft = this::translateDraft;
    private boolean settingSource;
    private TextView clearSource, inputMode;
    private boolean editingPane;
    private final java.util.concurrent.ThreadPoolExecutor draftWork = new java.util.concurrent.ThreadPoolExecutor(
            2,2,15L,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(1),
            new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    private TextView interpretationTargetView;
    private Button interpretationMainButton;
    private Button interpretationMuteButton;
    // Screen-local, independent of the speaker, microphone and background AI route.
    private Button phoneOutputButton, glassesOutputButton;
    private boolean outputToGlasses, lastInterpretationLocal;
    private boolean partnerOutputSelected, myGlasses, partnerGlasses=true;
    private boolean interpretationMuted;
    private final StringBuilder interpretationSources = new StringBuilder();
    private final StringBuilder interpretationTargets = new StringBuilder();
    private HistoryDialog historyDialog;
    private final WatchCommand watchCommand = new WatchCommand();
    private boolean voiceCommandBusy, closingQuestion, controlsVisible;
    private final GlassesControls hardware = new GlassesControls();
    private final PocketControls physicalKeys = new PocketControls();
    private long dialogueMicStartedAt;
    private boolean sharedDialogue;
    private final PocketMode.Screen pocketScreen = this::renderPocket;

    private void renderPocket(String message, int phase, String question, String answer) {
        if (disposed || !sharedDialogue || !appForeground || aiQuestionView == null) return;
        aiQuestionView.setText(phase == PocketMode.HEARING || question.isEmpty() ? message : question);
        if (phase == PocketMode.THINKING || phase == PocketMode.PHOTO) aiAnswerView.setText(message);
        else if (!answer.isEmpty()) aiAnswerView.setText(answer);
        else aiAnswerView.setText("답변 중에 이곳을 누르면 새 질문을 받아.");
        if (phase == PocketMode.IDLE && !PocketMode.READY.equals(message)) {
            if (question.isEmpty() || question.equals(message)) aiQuestionView.setText(message);
            else aiAnswerView.setText(answer.isEmpty() || answer.equals(message) ? message : answer + "\n" + message);
        }
        renderTalk(phase,PocketMode.available());
    }
    private final GlassesMediaKeys mediaKeys = new GlassesMediaKeys();
    private static final long INTERPRET_IDLE_MS = 20_000L;
    private int conversationIdleGeneration;
    private long conversationIdleDeadline;
    private Button conversationModeButton;
    private boolean visionInProgress;
    private GeminiVisionClient visionClient;
    private long lastAudioUi = 0;

    private TextView statusView;
    private TextView logView;
    private Spinner deviceSelector;
    private ScrollView logScroll;
    private Button connectButton;
    private Button startButton;
    private Button stopButton;
    private Button photoButton, previewButton;
    private boolean photoSubscribed, quickPhoto;
    private int photoRetries;
    private Button photoWifiButton;
    private EyevueWifiImporter wifiImporter;
    private final PhotoTransferSession transfer = new PhotoTransferSession();
    private boolean retryCapture;
    private String lastImportedPhoto;
    static final String EXTRA_PHOTO_NOTE = "home_photo_note";
    private static final String GET_ORIGINAL = "Wi-Fi 원본 가져오기";
    private FastCapture shot;
    private CheckBox fastPhotoToggle;
    private boolean externalShutter, linkHeld;
    private long heldUntil;
    private final Runnable releaseHeld = this::releaseHeldLink;
    private long wifiImportRequestedAt;
    private Button playButton;
    private Button recognizeButton;
    private Button systemRecognizeButton;
    private Button geminiRecognizeButton;
    private boolean geminiSpeechBusy;
    private Button talkButton;
    private LinearLayout diagnosticsPanel;
    private LinearLayout settingsConnectionPanel;
    private LinearLayout textQuestionPanel;
    private Button repeatForeign;
    private TextView photoLibraryHeading;
    private Button photoGalleryRefresh;
    private Button photoPickerButton;
    private boolean loadingPickedPhoto;
    private Button photoClearButton;
    private TextView diagnosticsView;
    private LinearLayout photosPanel;
    private LinearLayout accountPanel;
    private LinearLayout audioPanel;
    private LinearLayout translationPanel;
    private TextView translationInfo;
    private TextView incomingHelp;
    private TextView outboundInfo;
    private TextView clipHelp;
    private TextView watchHelp;
    private LinearLayout outboundPanelRoot;
    private LinearLayout screenRoot;
    private final java.util.IdentityHashMap<LinearLayout, java.util.ArrayList<LinearLayout>>
            accordionSections = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<LinearLayout, Button>
            accordionHeaders = new java.util.IdentityHashMap<>();
    private Button screenBackButton;
    private TextView screenTitle;
    private int featureScreen;
    private EditText translationInput;
    private Spinner incomingLanguageSelector;
    private Spinner targetLanguageSelector;
    private InterpretationDirection direction = new InterpretationDirection(0, InterpretationDirection.KOREAN);
    private volatile int interpretationSession;
    private boolean partnerTurn, partnerKeyCue, rearInput;
    private boolean glassesSubscribed;
    private InterpretationDirection screenPair(InterpretationDirection saved) {
        return featureScreen==1 && saved.to==InterpretationDirection.KOREAN ? saved.reversed() : saved;
    }

    private void bindDirection() {
        incomingLanguageSelector.setOnItemSelectedListener(null);
        targetLanguageSelector.setOnItemSelectedListener(null);
        incomingLanguageSelector.setSelection(direction.from, false);
        targetLanguageSelector.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, InterpretationDirection.NAMES));
        styleLanguageSelector(targetLanguageSelector);
        targetLanguageSelector.setSelection(direction.to, false);
        android.widget.AdapterView.OnItemSelectedListener listener =
                new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                                                View view, int position, long id) {
                if (position < 0 || position != parent.getSelectedItemPosition()) return;
                if (parent == incomingLanguageSelector) {
                    if (position != direction.from) changeDirection(new InterpretationDirection(position, direction.to));
                } else if (position < InterpretationDirection.NAMES.length && position != direction.to) {
                    changeDirection(new InterpretationDirection(direction.from, position));
                }
            }
        };
        incomingLanguageSelector.setOnItemSelectedListener(listener);
        targetLanguageSelector.setOnItemSelectedListener(listener);
        incomingLanguageSelector.setContentDescription("듣는 언어 " + direction.sourceName());
        targetLanguageSelector.setContentDescription("통역 언어 " + direction.targetName());
        if(mintSource!=null)mintSource.setText(direction.sourceName());
        if(mintTarget!=null)mintTarget.setText(direction.targetName());
        renderInterpreterStatus();
    }

    private void saveDirection() {
        if(featureScreen!=1)return;
        String language=direction.foreignCode();
        if(language==null)return;
        PocketMode.prefs(this).edit().putString(PocketMode.WATCH_LANG,language)
                .putInt("interpret_source",direction.from).putInt("interpret_target",direction.to).apply();
    }

    private void changeDirection(InterpretationDirection next) {
        if (disposed || (next.from == direction.from && next.to == direction.to)) return;
        setPaneEditing(false);
        pendingInterpretPermission=false;
        String retained = direction.from == next.from ? typed.source() : "";
        cancelDraft();
        stopConversationMode();
        direction = next;
        saveDirection();
        bindDirection();
        translationInput.setText("");
        translationResult.setText("");
        lastKoreanTranslation = "";
        shareTranslationButton.setEnabled(false);
        interpretationSources.setLength(0);
        interpretationTargets.setLength(0);
        interpretationSourceView.setHint(direction.sourceName()+(editingPane?" 문장을 입력하세요":"로 말하려면 누르세요"));
        setSource(retained);
        editDraft(retained);

    }

    private void listenAgain(long delay) {
        // Each tap authorizes one utterance. Even an empty result must not reopen a pane.
        if(featureScreen==1){
            stopConversationMode();
            if(mintTip!=null)mintTip.setText("듣지 못했어요. 말할 칸을 다시 눌러 주세요.");
            return;
        }
        final int session = interpretationSession;
        main.postDelayed(() -> {
            if (session == interpretationSession && conversationInterpretMode && !disposed &&
                    appForeground && controlsVisible && travelMic==null && incomingRecognizer == null && !translationInProgress)
                startIncomingRecognition();
        }, delay);
    }

    private Button incomingMicButton;
    private SpeechRecognizer incomingRecognizer;
    private TravelMic travelMic;
    private boolean localSentence;
    private volatile int translationAttempt;
    private TextView interpreterStatus;
    private Set<String> languagePacks;
    private int packRead;
    private Boolean lastConnection;
    private boolean heardOnlineSpeech;
    private android.net.ConnectivityManager.NetworkCallback interpretationNetwork;
    private final Runnable refreshConnection=this::connectionChanged;
    private final Runnable missingSpeech=()->{
        if(!disposed && controlsVisible && conversationInterpretMode && incomingRecognizer!=null
                && heardOnlineSpeech && !Travel.online(this,false))retryListening(true);
    };
    private boolean pendingInterpretPermission;
    private TextView translationResult;
    private Button translationButton;
    private Button outboundTranslationButton;
    private Button glassesToWatchButton;
    private Button watchSpeak;
    private boolean glassesToWatchBusy;
    private Spinner outboundLanguageSelector;
    private EditText outboundInput;
    private TextView outboundResult;
    private boolean outboundInProgress;
    private String lastOutboundText = "";
    private String lastOutboundCode = "ja";
    private WatchSpeechSender watchSpeechSender;
    private java.util.Locale lastOutboundLocale = java.util.Locale.JAPANESE;
    private boolean translationInProgress;
    private WatchTranslationNotifier watchNotifier;
    private String lastKoreanTranslation = "";
    private Button shareTranslationButton;
    private boolean oneButtonTalkActive;
    private VoiceEndpointDetector speechEndpoint = new VoiceEndpointDetector();
    private final VoiceEndpointDetector.Start captureStart = new VoiceEndpointDetector.Start();
    private boolean endpointChecking;
    private int endpointLastFrameCount;
    private static final long ENDPOINT_SAMPLE_MS = VoiceEndpointDetector.POLL_MS;
    private boolean shortInputWindow;
    private boolean aiSpeechPlaying;
    private TextView aiQuestionView;
    private String lastQuestion = "대화 시작을 누르거나 안경으로 호출해 줘.";
    private String lastAnswer = "답변을 듣다가 여기를 누르면 새 질문을 할 수 있어.";
    private TextView aiAnswerView;
    private ToneGenerator callTone;
    private Button askButton;
    private EditText promptInput;
    private EditText apiKeyInput;
    private TextView conversationView;
    private GeminiClient gemini;
    private SpeechOutput speechOutput;
    private AudioRouteMonitor routeMonitor;
    private TextView audioRouteView;
    private boolean userStoppedMic = true;
    private boolean aiRequestInProgress;
    private volatile int dialogueGeneration = 0;
    private LocalSpeechTranscriber transcriber;
    private Spinner volumeSelector;
    private static final float[] PLAYBACK_GAINS = {1f, 2f, 3f, 4f};
    private boolean micActive = false;
    private int micSessionGeneration = 0;
    private static final long MAX_MIC_SESSION_MS = 25000L;
    private boolean playbackInProgress = false;
    private final StringBuilder messages = new StringBuilder();

    private static UUID uuid(String shortUuid) {
        return UUID.fromString("0000" + shortUuid.toLowerCase() + "-0000-1000-8000-00805f9b34fb");
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { callTone = new ToneGenerator(AudioManager.STREAM_MUSIC, 55); }
        catch (RuntimeException ignored) { callTone = null; }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        gemini = new GeminiClient(this);
        visionClient = new GeminiVisionClient(this);
        watchNotifier = new WatchTranslationNotifier(this);
        watchSpeechSender = new WatchSpeechSender(this);
        photoLibrary = new GlassesPhotoLibrary(this);
        wifiImporter = new EyevueWifiImporter(this, new EyevueWifiImporter.Listener() {
            @Override public void status(String message) {
                if (!disposed && photoBusy) photoStatus.setText(message);
            }
            @Override public void original(byte[] jpeg, String name, long elapsedMs) {
                handleWifiOriginal(jpeg, name);
            }
            @Override public void failed(String message) { failPhoto(message); }
            @Override public void idleLinkLost() { releaseHeldLink(); }
            @Override public void choose(java.util.List<String> names,java.util.function.IntConsumer pick) {
                if (disposed || !appForeground || !photoBusy || featureScreen != 7 || isFinishing()) {
                    pick.accept(-1);
                    return;
                }
                photoStatus.setText("목록에서 저장할 사진 한 장을 골라 줘.");
                glassesChooser = new AlertDialog.Builder(MainActivity.this)
                        .setTitle("안경 원본 · 최신순")
                        .setItems(names.toArray(new String[0]),(dialog,index)->pick.accept(index))
                        .setNegativeButton("취소",(dialog,index)->pick.accept(-1))
                        .setOnCancelListener(dialog->pick.accept(-1)).show();
            }
        });
        featureScreen = getIntent().getIntExtra("feature", 0);
        android.content.SharedPreferences selections=PocketMode.prefs(this);
        direction=screenPair(InterpretationDirection.restore(selections.getString(PocketMode.WATCH_LANG,null),
                selections.getInt("interpret_source",-1),selections.getInt("interpret_target",-1)));
        buildUi();
        if (featureScreen == 0 && PocketMode.enabled(this)) {
            sharedDialogue = true;
            if (callTone != null) { callTone.release(); callTone = null; }
            return;
        }
        speechOutput = new SpeechOutput(this, message -> {
            if (disposed) return;
            log(message);
            if(featureScreen==1 && typed.action()==TypedTranslation.Action.STOP &&
                    ("AI 음성 재생 완료".equals(message) || message.contains("오류") ||
                     message.contains("실패") || message.contains("음성팩") || message.contains("준비되지"))) {
                typed.stop();
                setInterpretationButton(false);
            }
            if(featureScreen==1 && "AI 음성 재생 시작".equals(message) && mintTip!=null)
                mintTip.setText(outputToGlasses?"안경으로 재생 중":"폰 스피커로 재생 중");
            if(message.endsWith("출력 실패")){
                Toast.makeText(this,message+" · 미디어 출력을 확인해 주세요.",Toast.LENGTH_SHORT).show();
                if(conversationInterpretMode)stopConversationMode();
                if(featureScreen==0){aiSpeechPlaying=false;resetTalkButton();}
                return;
            }
            if(featureScreen==4){
                if("AI 음성 재생 시작".equals(message))photoAudio(true);
                else if("AI 음성 재생 완료".equals(message)||"TTS 재생 중 오류".equals(message))photoAudio(false);
            }
            if ("AI 음성 재생 시작".equals(message) && featureScreen == 0) {
                aiSpeechPlaying = true;
                if (talkButton != null) talkButton.setText("■  답변 중지");
                setControlsEnabled(isConnected);
            }
            if ("AI 음성 재생 완료".equals(message) && featureScreen == 0) {
                aiSpeechPlaying = false;
                if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
                setControlsEnabled(isConnected);
            }
            if(message.startsWith("선택한 언어의 음성팩") && featureScreen==1)
                android.widget.Toast.makeText(this,"번역문은 화면에서 볼 수 있어요. 해당 언어의 음성팩을 확인해 주세요.",android.widget.Toast.LENGTH_SHORT).show();
            if (conversationInterpretMode && ("AI 음성 재생 완료".equals(message)
                    || "TTS 재생 중 오류".equals(message) || message.startsWith("선택한 언어의 음성팩")
                    || "Android TTS 재생 요청 실패".equals(message))) {
                if(featureScreen==1){
                    stopConversationMode();
                }else{
                    scheduleConversationIdle();
                    listenAgain(1100L);
                }
            }
            if (featureScreen == 0 && ("TTS 재생 중 오류".equals(message) ||
                    "Android TTS 재생 요청 실패".equals(message))) {
                aiSpeechPlaying = false;
                resetTalkButton();
            }
        });
        routeMonitor = new AudioRouteMonitor(this, main, route -> {
            if (!disposed && audioRouteView != null) audioRouteView.setText(route);
        });
        routeMonitor.start();
        if (Build.VERSION.SDK_INT >= 31 &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 110);
        } else {
            listBondedDevices();
        }
        log("AI안경 · 헤이 엘리스 호출어 문장 처리 · 한국어 번역 메뉴");
        log("호출어는 앱 음성인식 중에만 처리됨. 안경 자체 펌웨어 호출어는 변경되지 않음.");
        log("API 키가 없다면 온라인 요청은 수행하지 않습니다.");
        log("개인 오디오/사진은 저장하지 않습니다. 임의 장치 초기화 명령을 사용하지 않습니다.");
    }

    private Button button(String name, LinearLayout parent) {
        Button b = new Button(this);
        b.setText(name);
        b.setAllCaps(false);
        b.setTextSize(15f);
        b.setTextColor(Color.rgb(233, 237, 246));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(52));
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setBackgroundTintList(null);
        b.setBackground(Mint.surface(this,Mint.RAIL,16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        parent.addView(b, params);
        return b;
    }

    private void primaryButton(Button b, int color) {
        b.setTextColor(Color.WHITE);
        b.setTextSize(17f);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setMinHeight(dp(64));
        b.setBackground(Mint.surface(this,Mint.SOFT,18));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(corner);
        return shape;
    }

    private LinearLayout collapsibleSection(LinearLayout parent, String label, boolean initiallyOpen) {
        Button toggle = button("▸  " + label, parent);
        toggle.setAllCaps(false);
        toggle.setTextSize(15);
        toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        toggle.setTextColor(Mint.TEXT);
        toggle.setBackground(Mint.surface(this,Mint.CARD,14));
        LinearLayout contents = new LinearLayout(this);
        contents.setOrientation(LinearLayout.VERTICAL);
        contents.setPadding(dp(12), dp(8), dp(12), dp(12));
        contents.setBackground(rounded(0xff14212a, dp(14)));
        contents.setVisibility(initiallyOpen ? View.VISIBLE : View.GONE);
        parent.addView(contents, new LinearLayout.LayoutParams(-1, -2));
        toggle.setText((initiallyOpen ? "▾  " : "▸  ") + label);
        java.util.ArrayList<LinearLayout> siblings = accordionSections.get(parent);
        if (siblings == null) {
            siblings = new java.util.ArrayList<>();
            accordionSections.put(parent, siblings);
        }
        siblings.add(contents);
        accordionHeaders.put(contents, toggle);
        toggle.setOnClickListener(v -> {
            boolean show = contents.getVisibility() != View.VISIBLE;
            if (show) {
                for (LinearLayout sibling : accordionSections.get(parent)) {
                    if (sibling == contents) continue;
                    sibling.setVisibility(View.GONE);
                    Button siblingToggle = accordionHeaders.get(sibling);
                    if (siblingToggle != null) {
                        CharSequence labelText = siblingToggle.getText();
                        String current = labelText == null ? "" : labelText.toString();
                        if (current.startsWith("▾  "))
                            siblingToggle.setText("▸  " + current.substring(3));
                    }
                }
            }
            contents.setVisibility(show ? View.VISIBLE : View.GONE);
            toggle.setText((show ? "▾  " : "▸  ") + label);
        });
        return contents;
    }

    /** Short acknowledgement tone follows the system's selected media output (glasses if routed). */
    private void playCallTone() {
        if (callTone != null) {
            try { callTone.startTone(ToneGenerator.TONE_PROP_BEEP, 110); }
            catch (RuntimeException ignored) { }
        }
    }

    /** Always use BLE-recorded Opus from the glasses, not the phone mic, for this first turn.
     * A short, decoded PCM window estimates speech followed by silence. This is an
     * experimental VAD and must be tuned against actual noise and device firmware.
     */
    private void startAutomaticEndpointCheck() {
        speechEndpoint = new VoiceEndpointDetector(rearInput || partnerTurn);
        endpointChecking = false;
        endpointLastFrameCount = 0;
        final int session = micSessionGeneration;
        main.postDelayed(() -> examineSpeechEndpoint(session), ENDPOINT_SAMPLE_MS);
        if(rearInput || partnerTurn)main.postDelayed(()->{
            if(!listening(session))return;
            int before=opusFrames.acceptedCount();
            main.postDelayed(()->{
                if(!listening(session) || !isConnected || !controlsVisible)return;
                long elapsed=android.os.SystemClock.elapsedRealtime()-dialogueMicStartedAt;
                if(captureStart.stalled(before,opusFrames.acceptedCount(),elapsed)){
                    sendCommand(new byte[]{0x57,0},"초기 음성 수신 복구");
                    main.postDelayed(()->{
                        if(!listening(session) || opusFrames.acceptedCount()!=before)return;
                        if(partnerTurn)partnerError("안경 마이크 연결을 확인해 주세요.");
                        else{
                            cancelActiveAiCapture();
                            updateAiCards("안경 음성 수신이 끊겼어.","안경 연결을 확인하고 다시 눌러 줘.");
                        }
                    },1200L);
                }
            },420L);
        },820L);
        if (shortInputWindow) {
            final long began = android.os.SystemClock.elapsedRealtime();
            main.postDelayed(() -> checkShortInputDeadline(session, began), VoiceEndpointDetector.FOLLOW_UP_MS);
        }
    }

    private boolean listening(int session) {
        return !disposed && appForeground && micActive && oneButtonTalkActive && session == micSessionGeneration;
    }

    private void checkShortInputDeadline(int session, long began) {
        if (!listening(session) || !shortInputWindow || speechEndpoint.hasHeardSpeech()) return;
        long elapsed = android.os.SystemClock.elapsedRealtime() - began;
        if (!speechEndpoint.shouldExpire(true, elapsed)) {
            main.postDelayed(() -> checkShortInputDeadline(session, began), VoiceEndpointDetector.FOLLOW_UP_MS - elapsed);
            return;
        }
        // The periodic check may have run just before a late reply. Only examine audio
        // captured by the deadline. Never start a new window or play another tone.
        final java.util.List<byte[]> tail = opusFrames.recentFrames(45);
        if (tail.isEmpty()) { endQuietWindow(session); return; }
        main.postDelayed(() -> endQuietWindow(session), 350L); // bounded decoder watchdog
        new Thread(() -> {
            boolean heard = false;
            try {
                OpusPcmDecoder.Result audio = OpusPcmDecoder.decode(tail);
                heard = VoiceEndpointDetector.containsSpeech(audio.pcm, audio.sampleRate, audio.channelCount, 800);
            } catch (Exception ignored) { }
            final boolean voice = heard;
            main.post(() -> {
                if (!listening(session) || !shortInputWindow || speechEndpoint.hasHeardSpeech()) return;
                if (voice) {
                    speechEndpoint.sample(true);
                    updateAiCards("듣고 있어. 계속 말해 줘.", "");
                } else endQuietWindow(session);
            });
        }, "m98-final-speech-check").start();
    }

    private void endQuietWindow(int session) {
        if (listening(session) && shortInputWindow && !speechEndpoint.hasHeardSpeech()) {
            cancelActiveAiCapture();
            discardQuietInput();
        }
    }

    private void discardQuietInput() {
        opusFrames.clear();
        updateAiCards(lastQuestion, lastAnswer);
        resetTalkButton();
    }

    private void examineSpeechEndpoint(int session) {
        if (disposed || !oneButtonTalkActive || !micActive ||
                session != micSessionGeneration) return;
        if (endpointChecking) {
            main.postDelayed(() -> examineSpeechEndpoint(session), ENDPOINT_SAMPLE_MS);
            return;
        }
        int count = opusFrames.acceptedCount();
        if (count < 10 || count == endpointLastFrameCount) {
            if (speechEndpoint.hasHeardSpeech() && speechEndpoint.sample(false)) finishSpokenQuestion(true);
            else main.postDelayed(() -> examineSpeechEndpoint(session), ENDPOINT_SAMPLE_MS);
            return;
        }
        endpointLastFrameCount = count;
        java.util.List<byte[]> frames = opusFrames.recentFrames(VoiceEndpointDetector.WINDOW_FRAMES);
        endpointChecking = true;
        final boolean boost=rearInput || partnerTurn;
        new Thread(() -> {
            VoiceEndpointDetector.Window speech = null;
            try {
                OpusPcmDecoder.Result audio = OpusPcmDecoder.decode(frames);
                if(boost)audio=OpusPcmDecoder.withPlaybackGain(audio,2f);
                speech = VoiceEndpointDetector.analyze(audio.pcm, audio.sampleRate,
                        audio.channelCount, VoiceEndpointDetector.WINDOW_MS, Math.max(0,count-frames.size())*20,true);
            } catch (Exception ignored) { /* Keep recording; manual stop still works. */ }
            final VoiceEndpointDetector.Window measured = speech;
            main.post(() -> {
                if (!listening(session)) return;
                endpointChecking = false;
                boolean started = speechEndpoint.hasHeardSpeech();
                if (speechEndpoint.sampleClip(measured,count,opusFrames.acceptedCount())) {
                    finishSpokenQuestion(true);
                    return;
                }
                if (!started && speechEndpoint.hasHeardSpeech()) {
                    android.content.Context app = getApplicationContext();
                    final boolean partner=partnerTurn;
                    if(partner)pauseConversationIdle();
                    new Thread(() -> Travel.prepareVoice(app,partner), "m98-prepare-speech").start();
                    if (shortInputWindow) updateAiCards("듣고 있어. 계속 말해 줘.", "");
                }
                main.postDelayed(() -> examineSpeechEndpoint(session), speechEndpoint.nextPollMs());
            });
        }, "glasses-voice-endpoint").start();
    }

    private boolean canUseDialogue() {
        return featureScreen == 0 && controlsVisible && appForeground && !disposed &&
                isConnected && writeCharacteristic != null && !conversationInterpretMode;
    }

    private void updateDialogueKeys() {
        boolean active = canUseDialogue();
        // Generic media keys are not proof of an intentional microphone request.
        mediaKeys.update(this,active && aiSpeechPlaying,aiSpeechPlaying,
                stop -> { if(stop)onDialogueKey(false,true); });
    }

    private void onVoiceEvent(GlassesControls.Event event) {
        if (event == GlassesControls.Event.INVOKE && micActive &&
                android.os.SystemClock.elapsedRealtime() - dialogueMicStartedAt < 600L) return;
        boolean talking = aiSpeechPlaying || (speechOutput != null && speechOutput.hasUtterance());
        boolean busy = talking || micActive || closingQuestion || aiRequestInProgress ||
                voiceCommandBusy || voicePhotoPending || visionInProgress;
        PocketControls.Step decision = physicalKeys.key(event,
                android.os.SystemClock.elapsedRealtime(),busy,micActive,talking);
        switch (decision) {
            case CAMERA_KEY:
                if (PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true)) {
                    stopDialogue();
                    watchCommand.clear();
                    captureForVoiceQuestion(PocketShot.PROMPT, true);
                }
                break;
            case LISTEN: startGlassesAiCapture(false,false,true); break;
            case NATIVE_LISTEN: startGlassesAiCapture(false,true); break;
            case STOP:
                stopDialogue();
                updateAiCards("대화를 멈췄어.", "");
                break;
            case END: if (oneButtonTalkActive && micActive) checkMicEnd(); break;
            default: break;
        }
    }

    private void checkMicEnd() {
        long now=android.os.SystemClock.elapsedRealtime();
        int count=opusFrames.acceptedCount();
        if (count==0 && now-dialogueMicStartedAt<180L) return;
        if (!captureStart.early(now,dialogueMicStartedAt,count)) {
            finishSpokenQuestion(true,true);
            return;
        }
        if (!captureStart.defer(count)) return;
        int session=micSessionGeneration;
        main.postDelayed(() -> settleMicEnd(session,true),VoiceEndpointDetector.Start.SETTLE_MS);
    }

    private void settleMicEnd(int session, boolean checkTail) {
        if (!listening(session)) return;
        int received=opusFrames.acceptedCount();
        if(checkTail && captureStart.draining(received)) {
            main.postDelayed(() -> settleMicEnd(session,false),160L);
            return;
        }
        if (captureStart.continued(received)) return;
        long elapsed=android.os.SystemClock.elapsedRealtime()-dialogueMicStartedAt;
        if (isConnected && writeCharacteristic!=null && captureStart.canResume(received,elapsed)
                && sendCommand(new byte[]{0x57,0x00},"AI 질문 수신 복구")) {
            main.postDelayed(() -> {
                if(listening(session) && opusFrames.acceptedCount()==received) finishSpokenQuestion(true);
            },1200L);
            return;
        }
        finishSpokenQuestion(true,true);
    }

    private void onDialogueKey(boolean nativeWake, boolean stopOnly) {
        if (!canUseDialogue() || playbackInProgress) return;
        GlassesControls.Action action = hardware.button(android.os.SystemClock.elapsedRealtime(),
                nativeWake, stopOnly, aiSpeechPlaying || (speechOutput != null && speechOutput.hasUtterance()),
                micActive, closingQuestion || aiRequestInProgress || voiceCommandBusy ||
                        voicePhotoPending || visionInProgress);
        if (action == GlassesControls.Action.IGNORE) return;
        if (action == GlassesControls.Action.STOP || action == GlassesControls.Action.INTERRUPT)
            stopDialogue();
        if (action == GlassesControls.Action.STOP) {
            updateAiCards("대화를 멈췄어.", "");
            return;
        }
        if (action == GlassesControls.Action.INTERRUPT && !nativeWake) playCallTone();
        startGlassesAiCapture(action == GlassesControls.Action.INTERRUPT, nativeWake);
    }

    private void stopDialogue() {
        ++dialogueGeneration;
        if (closingQuestion || voiceCommandBusy || aiRequestInProgress || micActive)
            updateAiCards(lastQuestion, lastAnswer);
        closingQuestion = false;
        voiceCommandBusy = false;
        aiRequestInProgress = false;
        if (askButton != null) askButton.setEnabled(true);
        if (voicePhotoPending) {
            voicePhotoPending = false;
            voicePhotoQuestion = null;
            if (photoBusy) finishWifiTransferSafely(false);
            else ++photoGeneration;
        }
        aiSpeechPlaying = false;
        if (speechOutput != null) speechOutput.stop();
        if (micActive) cancelActiveAiCapture();
        opusFrames.clear();
        resetTalkButton();
    }

    private void resetTalkButton() {
        if (talkButton != null && !micActive && !aiSpeechPlaying && !aiRequestInProgress &&
                !voiceCommandBusy && !closingQuestion) talkButton.setText("🎙  AI 대화 시작");
        setControlsEnabled(isConnected);
    }

    private void finishSpokenQuestion(boolean automatic) { finishSpokenQuestion(automatic, false); }

    private void finishSpokenQuestion(boolean automatic, boolean alreadyStopped) {
        if (!oneButtonTalkActive || !micActive) return;
        if(partnerTurn){finishPartnerMic(alreadyStopped);return;}
        final long captureEnd = android.os.SystemClock.elapsedRealtime();
        oneButtonTalkActive = false;
        micActive = false;
        micSessionGeneration++;
        userStoppedMic = true;
        final int turn = dialogueGeneration;
        closingQuestion = true;
        if (!alreadyStopped) sendCommand(new byte[]{0x56, 0x00}, "AI 질문 종료");
        if (talkButton != null) talkButton.setText("■  음성 확인 중지");
        setControlsEnabled(isConnected);
        shortInputWindow = false;
        log(automatic ? "말끝 감지 · 음성 확인" : "수동 질문 종료 · 음성 확인");
        main.postDelayed(() -> {
            if (turn != dialogueGeneration) return;
            closingQuestion = false;
            if (!disposed && appForeground && isConnected && !micActive) handleRecordedGlassesCommand(captureEnd);
            resetTalkButton();
        }, 180L);
    }

    private void armMicSafetyStop() {
        final int generation = ++micSessionGeneration;
        main.postDelayed(() -> {
            if (disposed || generation != micSessionGeneration || !micActive) return;
            if (oneButtonTalkActive && speechEndpoint.hasHeardSpeech()) {
                log("25초 제한 도달 · 수신한 질문을 자동 처리해.");
                finishSpokenQuestion(true);
                return;
            }
            micActive = false;
            oneButtonTalkActive = false;
            userStoppedMic = true;
            sendCommand(new byte[]{0x56, 0x00}, "안전 제한으로 마이크 종료");
            if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
            setControlsEnabled(isConnected);
            if(partnerTurn){partnerError("상대방의 목소리를 감지하지 못했어요.");return;}
            if (featureScreen == 0) discardQuietInput();
            log("마이크 25초 안전 제한으로 자동 종료 · 클라우드 자동 전송 없음");
        }, MAX_MIC_SESSION_MS);
    }

    private void startGlassesAiCapture(boolean shortWindow) { startGlassesAiCapture(shortWindow, false); }

    private void startGlassesAiCapture(boolean shortWindow, boolean nativeStreaming) {
        startGlassesAiCapture(shortWindow,nativeStreaming,false);
    }
    private void startGlassesAiCapture(boolean shortWindow, boolean nativeStreaming,boolean rear) {
        if (disposed || !appForeground || !isConnected || writeCharacteristic == null || micActive) return;
        rearInput=rear;
        updateAiCards(rear?"한국어 질문이나 상대방의 말을 듣고 있어.":"듣고 있어. 질문을 말해 줘.", "");
        dialogueMicStartedAt = android.os.SystemClock.elapsedRealtime();
        oneButtonTalkActive = true;
        speechEndpoint = new VoiceEndpointDetector();
        shortInputWindow = shortWindow;
        if (!shortWindow && !nativeStreaming) playCallTone();
        captureStart.reset(!shortWindow && !nativeStreaming);
        opusFrames.startQuestion();
        audioPackets = 0;
        micActive = true;
        armMicSafetyStop();
        userStoppedMic = false;
        if (!shortWindow) dialogueGeneration++;
        final int session = micSessionGeneration;
        // A native wake is followed by Opus frames without a second start command.
        if (nativeStreaming) startAutomaticEndpointCheck();
        else main.postDelayed(() -> {
            if (!disposed && isConnected && micActive && session == micSessionGeneration) {
                if (opusFrames.acceptedCount()==0 && !sendCommand(new byte[]{0x57, 0x00}, "AI 질문 시작")) {
                    if(rear){
                        main.postDelayed(()->{
                            if(!listening(session))return;
                            if(opusFrames.acceptedCount()>0 || sendCommand(new byte[]{0x57,0},"AI 질문 시작 재시도"))
                                startAutomaticEndpointCheck();
                            else{
                                cancelActiveAiCapture();
                                updateAiCards("안경 마이크를 열지 못했어.","다시 눌러 줘.");
                            }
                        },180L);
                        return;
                    }
                    cancelActiveAiCapture();
                    updateAiCards("안경 마이크를 열지 못했어. 다시 눌러 줘.", "");
                    return;
                }
                startAutomaticEndpointCheck();
            }
        }, shortWindow ? 125L : 180L); // let the 110 ms start cue finish first
        if (talkButton != null) talkButton.setText("■  질문 끝내기");
        setControlsEnabled(isConnected);
    }

    private void cancelActiveAiCapture() {
        ++micSessionGeneration;
        micActive = false;
        oneButtonTalkActive = false;
        shortInputWindow = false;
        userStoppedMic = true;
        if (isConnected && writeCharacteristic != null)
            sendCommand(new byte[]{0x56, 0x00}, "AI 듣기 중지");
        if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
        setControlsEnabled(isConnected);
    }

    private void stopMicWhenLeavingScreen() {
        shortInputWindow = false;
        if (!micActive) return;
        ++micSessionGeneration;
        micActive = false;
        oneButtonTalkActive = false;
        userStoppedMic = true;
        sendCommand(new byte[]{0x56, 0x00}, "화면 종료로 마이크 중지");
        if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
        setControlsEnabled(isConnected);
        log("앱 화면을 떠나서 안경 마이크 중지 · 녹음 파일 없음");
    }

    private void buildUi() {
        ScrollView fullPage = new ScrollView(this);
        fullPage.setFillViewport(true);
        // Keep all app content above system navigation controls and below the status bar.
        // Android 15 enforces edge-to-edge for targetSdk 35; older Android versions
        // may also deliver system insets when decor fitting is enabled.
        fullPage.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = Math.max(bars.bottom, insets.getInsets(
                        android.view.WindowInsets.Type.ime()).bottom);
                if (insets.isVisible(android.view.WindowInsets.Type.ime())) {
                    view.postDelayed(() -> {
                        View focused = getCurrentFocus();
                        if (focused instanceof EditText && focused.isAttachedToWindow()) {
                            focused.requestRectangleOnScreen(new Rect(0, 0,
                                    focused.getWidth(), focused.getHeight() + dp(20)), false);
                        }
                    }, 120L);
                }
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, top, 0, bottom);
            return insets;
        });
        fullPage.setClipToPadding(false);
        fullPage.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout root = new LinearLayout(this);
        screenRoot = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(24));
        root.setBackgroundColor(Mint.BG);

        screenBackButton = button("←", root);
        screenBackButton.setAllCaps(false);
        screenBackButton.setTextSize(24f);
        screenBackButton.setTextColor(Color.WHITE);
        screenBackButton.setIncludeFontPadding(false);
        screenBackButton.setPadding(0, 0, 0, dp(2));
        screenBackButton.setBackgroundColor(Color.TRANSPARENT);
        screenBackButton.setContentDescription("뒤로가기");
        screenBackButton.setMinWidth(dp(44));
        screenBackButton.setMinHeight(dp(44));
        screenBackButton.setGravity(Gravity.CENTER);
        screenBackButton.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        screenBackButton.setOnClickListener(v -> finish());
        screenTitle = new TextView(this);
        screenTitle.setTextSize(25);
        screenTitle.setTextColor(Mint.TEXT);
        screenTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        screenTitle.setPadding(dp(4), dp(8), dp(4), dp(14));
        root.addView(screenTitle);
        TextView header = new TextView(this);
        header.setText("AI안경");
        header.setTextColor(Mint.TEXT);
        header.setTextSize(29f);
        header.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(54)));

        TextView tagline = new TextView(this);
        tagline.setText("헤이 엘리스  ·  내 손안의 AI 비서");
        tagline.setTextColor(Mint.MUTED);
        tagline.setTextSize(14f);
        root.addView(tagline, new LinearLayout.LayoutParams(-1, dp(36)));

        statusView = new TextView(this);
        statusView.setText("연결되지 않음");
        statusView.setTextSize(16f);
        statusView.setPadding(dp(14), dp(14), dp(14), dp(14));
        statusView.setTextColor(Mint.TEXT);
        statusView.setBackground(rounded(Color.rgb(27, 33, 42), dp(16)));
        root.addView(statusView, new LinearLayout.LayoutParams(-1, -2));

        deviceSelector = new Spinner(this);
        root.addView(deviceSelector, new LinearLayout.LayoutParams(-1, 60));

        Button reloadButton = button("페어링된 기기 새로고침", root);
        reloadButton.setOnClickListener(v -> listBondedDevices());

        reconnectToggle = new CheckBox(this);
        reconnectToggle.setText("연결이 끊기면 다시 연결");
        reconnectToggle.setTextColor(Mint.TEXT);
        reconnectToggle.setChecked(true);
        reconnectToggle.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) {
                reconnectGeneration++;
                reconnectAttempts = 0;
                if (waitingForRange && !isConnected) disconnectInternal(false);
                log("자동 재연결 중지");
            }
        });
        root.addView(reconnectToggle);

        connectButton = button("안경 연결", root);
        connectButton.setOnClickListener(v -> {
            if (isConnected || gatt != null) disconnect();
            else connectSelected();
        });
        keepBackgroundToggle = new CheckBox(this);
        keepBackgroundToggle.setText("휴대폰 재시작·백그라운드에서 안경 자동 연결 (알림 표시)");
        keepBackgroundToggle.setTextColor(Mint.TEXT);
        keepBackgroundToggle.setChecked(getSharedPreferences(
                GlassesBackgroundService.PREFS, MODE_PRIVATE).getBoolean(
                GlassesBackgroundService.KEY_KEEP, true));
        keepBackgroundToggle.setOnCheckedChangeListener((button, checked) -> {
            getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE)
                    .edit().putBoolean(GlassesBackgroundService.KEY_KEEP, checked).apply();
            if (!checked) {
                PocketMode.configure(this,false);
                stopService(new Intent(this, GlassesBackgroundService.class));
            }
        });
        root.addView(keepBackgroundToggle);

        TextView callout = new TextView(this);
        callout.setText("말 걸기");
        callout.setTextSize(18);
        callout.setTextColor(Mint.TEXT);
        callout.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        callout.setPadding(0, dp(20), 0, dp(6));
        root.addView(callout);
        talkButton = button("🎙  AI 대화 시작", root);
        talkButton.setTextColor(Color.WHITE);
        talkButton.setTextSize(19f);
        talkButton.setAllCaps(false);
        primaryButton(talkButton, Color.rgb(57, 87, 151));
        talkButton.setOnClickListener(v -> {
            if (sharedDialogue) { PocketMode.talk(); return; }
            if (closingQuestion || voiceCommandBusy || aiRequestInProgress) {
                stopDialogue();
                return;
            }
            if (aiSpeechPlaying || (speechOutput != null && speechOutput.hasUtterance())) {
                stopDialogue();
                return;
            }
            // Stopping an active microphone must always work, including after a BLE loss.
            if (oneButtonTalkActive) {
                if (isConnected && writeCharacteristic != null) finishSpokenQuestion(false);
                else cancelActiveAiCapture();
                return;
            }
            if (!isConnected || writeCharacteristic == null) {
                log("안경 연결을 확인해 줘.");
                return;
            }
            startGlassesAiCapture(false);
        });

        TextView promptLabel = new TextView(this);
        promptLabel.setText("직접 질문하기");
        promptLabel.setVisibility(View.GONE);
        promptLabel.setTextSize(17f);
        promptLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        promptLabel.setTextColor(Mint.MUTED);
        promptLabel.setPadding(dp(10), dp(18), dp(6), dp(12));
        root.addView(promptLabel);
        promptInput = new EditText(this);
        promptInput.setHint("질문을 입력해 줘");
        promptInput.setSingleLine(false);
        promptInput.setMinLines(1);
        promptInput.setTextSize(17f);
        promptInput.setGravity(Gravity.TOP | Gravity.START);
        promptInput.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable inputFrame = rounded(Color.rgb(24, 26, 33), dp(12));
        inputFrame.setStroke(dp(2), Color.rgb(61, 88, 145));
        promptInput.setBackground(inputFrame);
        promptInput.setTextColor(Color.rgb(238, 241, 245));
        promptInput.setHintTextColor(Color.rgb(143, 151, 166));
        root.addView(promptInput, new LinearLayout.LayoutParams(-1, dp(72)));
        // Keep editable fields visible above Samsung / Google keyboard on focus.
        View.OnFocusChangeListener scrollAboveKeyboard = (view, hasFocus) -> {
            if (hasFocus) view.postDelayed(() -> {
                if (view.hasFocus()) view.requestRectangleOnScreen(new Rect(
                        0, 0, view.getWidth(), view.getHeight() + dp(24)), false);
            }, 280L);
        };
        promptInput.setOnFocusChangeListener(scrollAboveKeyboard);

        askButton = button("질문 보내기", root);
        primaryButton(askButton, Color.rgb(39, 47, 67));
        askButton.setOnClickListener(v -> {
            String prompt = promptInput.getText().toString().trim();
            if (!prompt.isEmpty()) askGemini(prompt);
            else log("질문을 입력하거나 안경 음성 인식을 사용해 줘.");
        });



        translationPanel = collapsibleSection(root, "여행 번역 · 한국어로 듣기", false);
        translationInfo = new TextView(this);
        translationInfo.setText("말하는 내용을 한국어로");
        translationInfo.setTextColor(Mint.MUTED);
        translationPanel.addView(translationInfo);
        translationInput = new EditText(this);
        translationInput.setHint("예: Where is the nearest station?");
        translationInput.setSingleLine(false);
        translationInput.setMinLines(2);
        translationPanel.addView(translationInput, new LinearLayout.LayoutParams(-1, dp(96)));
        translationInput.setOnFocusChangeListener(scrollAboveKeyboard);
        incomingHelp = new TextView(this);
        incomingHelp.setText("음성 통역");
        incomingHelp.setTextColor(Mint.MUTED);
        translationPanel.addView(incomingHelp);
        incomingLanguageSelector = new Spinner(this);
        incomingLanguageSelector.setAdapter(new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, InterpretationDirection.NAMES));
        translationPanel.addView(incomingLanguageSelector, new LinearLayout.LayoutParams(-1, dp(52)));
        incomingMicButton = button("🎤 한 문장 듣기", translationPanel);
        incomingMicButton.setOnClickListener(v -> startIncomingRecognition());
        conversationModeButton = button("🗣 대화 통역 시작", translationPanel);
        primaryButton(conversationModeButton, Color.rgb(29, 96, 88));
        conversationModeButton.setOnClickListener(v -> {
            if (conversationInterpretMode) stopConversationMode();
            else startConversationMode(false);
        });
        broadcastModeButton = button("📺 실시간 통역 시작", translationPanel);
        primaryButton(broadcastModeButton, Color.rgb(106, 76, 42));
        broadcastModeButton.setOnClickListener(v -> {
            if (conversationInterpretMode) stopConversationMode();
            else startConversationMode(true);
        });
        TextView historyLabel = new TextView(this);
        historyLabel.setText("통역 기록");
        historyLabel.setTextSize(13f);
        translationPanel.addView(historyLabel);
        historyLabel.setVisibility(View.GONE);
        conversationHistoryScroll = new ScrollView(this);
        conversationHistoryView = new TextView(this);
        conversationHistoryView.setTextSize(17f);
        conversationHistoryView.setPadding(dp(12), dp(12), dp(12), dp(12));
        conversationHistoryView.setTextColor(Mint.TEXT);
        conversationHistoryView.setText(InterpretationHistory.read(this).isEmpty()
                ? "통역 내용이 여기에 표시돼." : InterpretationHistory.read(this));
        conversationHistoryScroll.addView(conversationHistoryView);
        translationPanel.addView(conversationHistoryScroll, new LinearLayout.LayoutParams(-1, dp(240)));
        Button clearHistory = button("🗑 통역 이력 지우기", translationPanel);
        clearHistory.setVisibility(View.GONE);
        clearHistory.setOnClickListener(v -> {
            InterpretationHistory.clear(this);
            conversationHistoryView.setText("대화 이력을 지웠어.");
        });
        translationButton = button("번역하기", translationPanel);
        translationButton.setOnClickListener(v -> translateText());
        translationResult = new TextView(this);
        translationResult.setText("한국어 번역 결과가 여기에 표시돼.");
        translationResult.setTextColor(Mint.TEXT);
        translationResult.setPadding(dp(8), dp(8), dp(8), dp(8));
        translationPanel.addView(translationResult);
        shareTranslationButton = button("⌚ 워치로 보내기", translationPanel);
        shareTranslationButton.setEnabled(false);
        shareTranslationButton.setOnClickListener(v -> {
            if (lastKoreanTranslation.isEmpty()) {
                log("먼저 번역을 완료해 줘.");
                return;
            }
            if (Build.VERSION.SDK_INT >= 33 && !watchNotifier.hasPermission()) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 112);
                log("알림 권한을 허용한 뒤 워치 전송 버튼을 다시 눌러 줘.");
                return;
            }
            if (watchNotifier.showTranslation(lastKoreanTranslation)) {
                log("알림 게시 요청 성공 · 휴대폰 알림창을 확인해 줘. 워치7 전달은 Wearable 설정에 따라 달라.");
            } else log("알림 게시 실패 · " + watchNotifier.failureReason());
        });

        // Explicit user-initiated Korean -> local speech. Watch gesture input is a separate
        // Wear OS integration; this phone UI does not claim to detect watch gestures.
        LinearLayout outboundPanel = collapsibleSection(root,
                "현지어로 대신 말하기 · Gemini", false);
        outboundPanelRoot = outboundPanel;
        outboundInfo = new TextView(this);
        outboundInfo.setText("내 말을 현지어로");
        outboundInfo.setTextColor(Mint.MUTED);
        outboundPanel.addView(outboundInfo);
        outboundLanguageSelector = new Spinner(this);
        String[] languages = WatchLanguages.LABELS;
        ArrayAdapter<String> outboundChoices = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, languages);
        outboundLanguageSelector.setAdapter(outboundChoices);
        final java.util.List<String> watchCodes = java.util.Arrays.asList(WatchLanguages.CODES);
        int savedLanguage = watchCodes.indexOf(PocketMode.prefs(this).getString(PocketMode.WATCH_LANG,"ja"));
        outboundLanguageSelector.setSelection(Math.max(0,savedLanguage),false);
        if (featureScreen == 3) outboundLanguageSelector.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                    @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
                                                         int position, long id) {
                        if (position >= 0 && position < watchCodes.size() && position == parent.getSelectedItemPosition())
                            PocketMode.prefs(MainActivity.this).edit()
                                    .putString(PocketMode.WATCH_LANG,watchCodes.get(position)).apply();
                    }
                });
        outboundPanel.addView(outboundLanguageSelector,
                new LinearLayout.LayoutParams(-1, dp(56)));
        outboundInput = new EditText(this);
        outboundInput.setHint("예: 가장 가까운 지하철역이 어디예요?");
        outboundInput.setSingleLine(false);
        outboundInput.setMinLines(2);
        outboundInput.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable foreignInputFrame = rounded(Color.rgb(24, 26, 33), dp(12));
        foreignInputFrame.setStroke(dp(2), Color.rgb(61, 88, 145));
        outboundInput.setBackground(foreignInputFrame);
        outboundInput.setTextColor(Color.rgb(238, 241, 245));
        outboundInput.setHintTextColor(Color.rgb(143, 151, 166));
        outboundPanel.addView(outboundInput, new LinearLayout.LayoutParams(-1, dp(108)));
        outboundInput.setOnFocusChangeListener(scrollAboveKeyboard);
        outboundTranslationButton = button("⌚ 워치로 보내기", outboundPanel);
        primaryButton(outboundTranslationButton, Color.rgb(76, 62, 124));
        outboundTranslationButton.setOnClickListener(v -> translateAndSpeakOutbound());
        glassesToWatchButton = button("🎤 안경 음성 → 워치로", outboundPanel);
        glassesToWatchButton.setOnClickListener(v -> speakRecordedGlassesOnWatch());
        clipHelp = new TextView(this);
        clipHelp.setText("");
        clipHelp.setTextColor(Mint.MUTED);
        outboundPanel.addView(clipHelp);

        outboundResult = new TextView(this);
        outboundResult.setText("번역 결과");
        outboundResult.setTextColor(Mint.TEXT);
        outboundResult.setTextSize(16f);
        outboundResult.setTextIsSelectable(true);
        outboundResult.setPadding(dp(10), dp(12), dp(10), dp(12));
        outboundPanel.addView(outboundResult);
        watchSpeak = button("이전 번역 다시 보내기", outboundPanel);
        watchSpeak.setOnClickListener(v -> {
            if (lastOutboundText.isEmpty()) {
                outboundResult.setText("먼저 번역을 완료해 줘.");
                return;
            }
            watchSpeechSender.speak(lastOutboundText, lastOutboundCode, (success, message) ->
                    main.post(() -> {
                        if (!disposed) log(message);
                    }));
        });
        watchHelp = new TextView(this);
        watchHelp.setText("");
        watchHelp.setTextColor(Mint.MUTED);
        outboundPanel.addView(watchHelp);
        repeatForeign = button("다시 듣기", outboundPanel);
        repeatForeign.setOnClickListener(v -> {
            if (lastOutboundText.isEmpty()) {
                outboundResult.setText("먼저 현지어 번역을 해 줘.");
                return;
            }
            if (speechOutput != null) speechOutput.speakInLanguage(lastOutboundText, lastOutboundLocale);
        });

        photosPanel = collapsibleSection(root, "사진 · 사물 알아보기", false);
        diagnosticsPanel = collapsibleSection(root, "고급 진단", false);
        Button inspectButton = button("통합 진단 실행 (개인정보 미포함)", diagnosticsPanel);
        diagnosticsView = new TextView(this);
        diagnosticsView.setText("통합 테스트 준비 상태를 확인할 수 있어.");
        diagnosticsView.setTextColor(Mint.TEXT);
        diagnosticsView.setTextIsSelectable(true);
        diagnosticsView.setPadding(dp(10), dp(12), dp(10), dp(12));
        diagnosticsPanel.addView(diagnosticsView);
        inspectButton.setOnClickListener(v -> diagnosticsView.setText(makeDiagnosticReport()));
        Button copyDiagnostics = button("진단 결과 복사하기", diagnosticsPanel);
        copyDiagnostics.setOnClickListener(v -> {
            String result = makeDiagnosticReport();
            if (diagnosticsView != null) diagnosticsView.setText(result);
            ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cb != null) {
                cb.setPrimaryClip(ClipData.newPlainText("AI안경 진단", result));
                log("개인정보 제외한 진단 내용을 클립보드에 복사함");
            }
        });

        startButton = button("안경 마이크 시작", diagnosticsPanel);
        startButton.setOnClickListener(v -> {
            if (playbackInProgress) {
                log("재생 중에는 마이크를 시작할 수 없습니다.");
                return;
            }
            opusFrames.clear();
            audioPackets = 0;
            micActive = true;
            armMicSafetyStop();
            userStoppedMic = false;
            dialogueGeneration++;
            if (speechOutput != null) speechOutput.stop();
            setControlsEnabled(isConnected);
            sendCommand(new byte[]{0x57, 0x00}, "마이크 시작");
            log("최대 약 10초 음성만 RAM에 보관. 종료한 후 재생 가능");
        });
        stopButton = button("안경 마이크 종료", diagnosticsPanel);
        stopButton.setOnClickListener(v -> {
            micActive = false;
            micSessionGeneration++;
            userStoppedMic = true;
            oneButtonTalkActive = false;
            if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
            sendCommand(new byte[]{0x56, 0x00}, "마이크 종료");
            setControlsEnabled(isConnected);
            log("수신 종료: 보관된 " + opusFrames.queueSize() + "프레임을 재생 버튼으로 확인");
        });
        photoLibraryHeading = new TextView(this);
        photoLibraryHeading.setText("사진첩");
        photoLibraryHeading.setTextSize(19);
        photoLibraryHeading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        photoLibraryHeading.setPadding(0, dp(8), 0, dp(8));
        photosPanel.addView(photoLibraryHeading);

        photoLibraryStatus = new TextView(this);
        photoLibraryStatus.setText("사진 불러오는 중");
        photoLibraryStatus.setTextColor(Mint.MUTED);
        photosPanel.addView(photoLibraryStatus);
        photoLibraryList = new LinearLayout(this);
        photoLibraryList.setOrientation(LinearLayout.VERTICAL);
        photosPanel.addView(photoLibraryList);
        photoGalleryRefresh = button("↻ 새로고침", photosPanel);
        photoGalleryRefresh.setOnClickListener(v -> refreshPhotoLibrary());
        photoWifiButton = button(GET_ORIGINAL, photosPanel);
        photoWifiButton.setAllCaps(false);
        photoWifiButton.setOnClickListener(v -> beginPhoto(false));

        photoButton = button("안경으로 사진 촬영", photosPanel);
        primaryButton(photoButton, Color.rgb(112, 60, 80));
        photoButton.setOnClickListener(v -> beginPhoto(true));

        photoPickerButton = button("휴대폰 사진 고르기", photosPanel);
        photoPickerButton.setOnClickListener(v -> {
            releaseHeldLink();
            if (photoSpeaking && speechOutput!=null) { speechOutput.stop(); photoAudio(false); }
            Intent picker = new Intent(Intent.ACTION_GET_CONTENT);
            picker.setType("image/*");
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(Intent.createChooser(picker, "분석할 사진 선택"), PHOTO_PICK_REQUEST); }
            catch (Exception ex) { log("사진 선택 앱을 열 수 없음"); }
        });

        photoPreview = new ImageView(this);
        photoPreview.setAdjustViewBounds(true);
        photoPreview.setMaxHeight(400);
        photoPreview.setOnClickListener(v -> {
            if (selectedJpeg == null) return;
            showPhotoFullscreen(selectedJpeg);
        });
        photosPanel.addView(photoPreview, new LinearLayout.LayoutParams(-1, -2));

        photoStatus = new TextView(this);
        photoStatus.setText("사진을 선택해 줘.");
        photoStatus.setTextColor(Mint.MUTED);
        photosPanel.addView(photoStatus);

        photoAnalyzeButton = button("✨ AI로 사진 설명 듣기", photosPanel);
        primaryButton(photoAnalyzeButton, Color.rgb(65, 78, 124));
        photoAnalyzeButton.setEnabled(false);
        photoAnalyzeButton.setVisibility(View.GONE);
        photoAnalyzeButton.setOnClickListener(v -> {
            if (photoSpeaking && speechOutput!=null) {
                speechOutput.stop();
                photoAudio(false);
            } else describeSelectedPhoto();
        });
        photoAnswerView = new TextView(this);
        photoAnswerView.setTextSize(16f);
        photoAnswerView.setTextColor(Color.rgb(230, 234, 241));
        photoAnswerView.setPadding(dp(16), dp(16), dp(16), dp(16));
        photoAnswerView.setBackground(rounded(Color.rgb(26, 32, 44), dp(16)));
        photoAnswerView.setVisibility(View.GONE);
        photosPanel.addView(photoAnswerView, new LinearLayout.LayoutParams(-1, -2));

        photoClearButton = button("선택 취소", photosPanel);
        photoClearButton.setOnClickListener(v -> {
            selectedJpeg = null;
            photoAssembler.reset();
            photoPreview.setImageDrawable(null);
            photoStatus.setText("미리보기만 닫았어 · 보관함 원본 사진은 그대로 있어.");
            if (photoAnalyzeButton != null) {
                photoAnalyzeButton.setEnabled(false);
                photoAnalyzeButton.setVisibility(View.GONE);
            }
        });
        TextView gainLabel = new TextView(this);
        gainLabel.setText("재생 음량 증폭 (자동 클리핑 방지)");
        gainLabel.setTextColor(Mint.MUTED);
        diagnosticsPanel.addView(gainLabel);
        volumeSelector = new Spinner(this);
        ArrayAdapter<String> volumeOptions = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"원본 1배", "음량 2배", "음량 3배", "음량 4배"});
        volumeSelector.setAdapter(volumeOptions);
        volumeSelector.setSelection(1);
        diagnosticsPanel.addView(volumeSelector, new LinearLayout.LayoutParams(-1, 54));

        playButton = button("녹음한 말 듣기 (휴대폰 출력)", diagnosticsPanel);
        playButton.setOnClickListener(v -> playBufferedAudio());
        recognizeButton = button("안경 음성 → 한국어 글자로 변환 (오프라인 실험)", diagnosticsPanel);
        recognizeButton.setOnClickListener(v -> recognizeBufferedAudio(false));
        systemRecognizeButton = button("기본 음성인식 엔진으로 재시험 (인터넷 처리 가능)", diagnosticsPanel);
        systemRecognizeButton.setOnClickListener(v -> recognizeBufferedAudio(true));
        // Explicit opt-in: sends the recorded clip to Gemini. No background upload.
        geminiRecognizeButton = button("☁ 안경 음성 → Gemini 한국어 받아쓰기 (녹음 전송)", diagnosticsPanel);
        geminiRecognizeButton.setOnClickListener(v -> recognizeWithGemini());


        // Advanced API key settings come AFTER the clearly visible question field.

        accountPanel = collapsibleSection(root, "AI 계정", false);

        apiKeyInput = new EditText(this);
        apiKeyInput.setSingleLine(true);
        apiKeyInput.setHint(gemini.hasKey() ? "API 키 저장됨 · 변경할 때만 입력" : "Gemini 무료 API 키 입력");
        apiKeyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        accountPanel.addView(apiKeyInput, new LinearLayout.LayoutParams(-1, dp(52)));
        apiKeyInput.setOnFocusChangeListener(scrollAboveKeyboard);
        // API-key field is initialized below; assign its focus listener afterwards.

        Button saveKeyButton = button("API 키 저장 (GitHub에 업로드되지 않음)", accountPanel);
        saveKeyButton.setOnClickListener(v -> {
            String key = apiKeyInput.getText().toString().trim();
            if (key.isEmpty()) {
                log("키를 변경할 때만 입력해 주세요. 기존 키는 그대로 유지합니다.");
                return;
            }
            try {
                gemini.saveKey(key);
                apiKeyInput.setText("");
                apiKeyInput.setHint("API 키 암호화 저장됨");
                log("API 키 AES-GCM 암호화 저장됨. 결제 계정 설정은 별도 확인 필요");
            } catch (Exception error) {
                log("API 키 저장 실패: " + error.getClass().getSimpleName());
            }
        });

        Button deleteKeyButton = button("Gemini API 키 삭제 · 대화 기록 비우기", accountPanel);
        deleteKeyButton.setOnClickListener(v -> {
            gemini.deleteKey();
            if (apiKeyInput != null) {
                apiKeyInput.setText("");
                apiKeyInput.setHint("Gemini 무료 API 키 입력");
            }
            if (conversationView != null) conversationView.setText("로컬 키와 AI 대화 내역 삭제됨");
            log("앱 내 API 키와 AI 대화 내역 삭제 완료");
        });

        audioRouteView = new TextView(this);
        audioRouteView.setText("휴대폰 오디오 출력 장치 확인 중...");
        audioRouteView.setTextSize(14f);
        audioRouteView.setTextColor(Mint.TEXT);
        audioPanel = collapsibleSection(root, "소리 설정", false);
        audioPanel.addView(audioRouteView);

        Button refreshRoute = button("안경 스피커 연결 상태 확인", audioPanel);
        refreshRoute.setOnClickListener(v -> {
            if (routeMonitor != null) routeMonitor.announce();
            log("BLE 마이크 연결과 음악/음성 출력 연결은 서로 별개야.");
        });

        Button openMediaSettings = button("휴대폰 Bluetooth 출력 설정 열기", audioPanel);
        openMediaSettings.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            } catch (Exception ex) {
                log("Bluetooth 설정 화면을 열 수 없음");
            }
        });

        Button stopSpeechButton = button("AI 목소리 즉시 멈춤", audioPanel);
        stopSpeechButton.setOnClickListener(v -> {
            if (speechOutput != null) speechOutput.stop();
            log("음성 재생 중지");
        });

        conversationView = new TextView(this);
        conversationView.setText("답변이 여기에 표시돼.");
        conversationView.setPadding(dp(12), dp(16), dp(12), dp(16));
        conversationView.setTextSize(16f);
        conversationView.setBackground(rounded(Color.rgb(24, 27, 36), dp(16)));
        conversationView.setTextColor(Mint.TEXT);
        root.addView(conversationView, new LinearLayout.LayoutParams(-1, -2));
        setControlsEnabled(false);

        TextView logTitle = new TextView(this);
        logTitle.setText("BLE 통신 로그 (오디오 원본 미저장)");
        logTitle.setTextColor(Mint.MUTED);
        diagnosticsPanel.addView(logTitle);

        logScroll = new ScrollView(this);
        logView = new TextView(this);
        logView.setTextColor(Mint.TEXT);
        logView.setTextSize(12);
        logView.setPadding(6, 6, 6, 6);
        logScroll.addView(logView);
        diagnosticsPanel.addView(logScroll, new LinearLayout.LayoutParams(-1, dp(230)));

        Button clearButton = button("로그 지우기", diagnosticsPanel);
        clearButton.setOnClickListener(v -> {
            messages.setLength(0);
            logView.setText("");
        });
        organizeDiagnostics();
        // The device selector and BLE controls belong only inside the collapsed
        // Settings / Device section, never between the page title and actions.
        textQuestionPanel = collapsibleSection(root, "⌨  직접 입력해서 질문", false);
        View[] questionControls = {promptInput, askButton};
        for (View control : questionControls) {
            ((android.view.ViewGroup) control.getParent()).removeView(control);
            textQuestionPanel.addView(control);
        }
        settingsConnectionPanel = collapsibleSection(root, "안경 연결", false);
        View[] deviceControls = {deviceSelector, reloadButton,
                reconnectToggle, connectButton, keepBackgroundToggle};
        for (View control : deviceControls) {
            ((android.view.ViewGroup) control.getParent()).removeView(control);
            settingsConnectionPanel.addView(control);
        }
        // Settings order: device → AI account → audio → diagnostics.
        // Reorder section pairs without rebuilding controls or losing callbacks.
        int connectionIndex = root.indexOfChild(settingsConnectionPanel);
        View connectionToggle = root.getChildAt(connectionIndex - 1);
        root.removeView(settingsConnectionPanel);
        root.removeView(connectionToggle);
        int beforeAccount = root.indexOfChild(accountPanel) - 1;
        root.addView(connectionToggle, beforeAccount);
        root.addView(settingsConnectionPanel, beforeAccount + 1);

        int diagnosticsIndex = root.indexOfChild(diagnosticsPanel);
        View diagnosticsToggle = root.getChildAt(diagnosticsIndex - 1);
        root.removeView(diagnosticsPanel);
        root.removeView(diagnosticsToggle);
        int afterAudio = root.indexOfChild(audioPanel) + 1;
        root.addView(diagnosticsToggle, afterAudio);
        root.addView(diagnosticsPanel, afterAudio + 1);
        fullPage.addView(root);
        setContentView(fullPage);
        showRequestedFeature();
    }

    private void moveDiagnosticView(View child, LinearLayout destination) {
        if (child.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) child.getParent()).removeView(child);
        destination.addView(child, new LinearLayout.LayoutParams(-1, -2));
    }

    /** One tap opens exactly one group. Unopened test controls remain hidden. */
    private void organizeDiagnostics() {
        java.util.ArrayList<View> old = new java.util.ArrayList<>();
        for (int i = 0; i < diagnosticsPanel.getChildCount(); i++)
            old.add(diagnosticsPanel.getChildAt(i));
        if (old.size() != 14) return; // Avoid breaking diagnostics if widgets change.
        LinearLayout check = collapsibleSection(diagnosticsPanel, "연결 상태 · 점검", false);
        LinearLayout microphone = collapsibleSection(diagnosticsPanel, "마이크 · 음성", false);
        LinearLayout logs = collapsibleSection(diagnosticsPanel, "통신 기록", false);
        for (int i = 0; i < old.size(); i++) {
            if (i < 3) moveDiagnosticView(old.get(i), check);
            else if (i < 11) moveDiagnosticView(old.get(i), microphone);
            else {
                View child = old.get(i);
                if (child == logScroll) {
                    ((android.view.ViewGroup) child.getParent()).removeView(child);
                    logs.addView(child, new LinearLayout.LayoutParams(-1, dp(230)));
                } else moveDiagnosticView(child, logs);
            }
        }
        diagnosticsPanel.setPadding(dp(10), dp(6), dp(10), dp(8));
    }

    private void refreshPhotoLibrary() {
        if (photoLibraryList==null || featureScreen!=7 || disposed) return;
        final int seq=++libraryGeneration;
        photoLibraryList.removeAllViews();
        java.io.File[] photos=photoLibrary.list();
        int count=Math.min(photos.length,30);
        photoLibraryStatus.setText(count==0?"아직 저장한 사진이 없어요.":
                "저장한 사진 "+photos.length+"장"+(photos.length>30?" · 최근 30장":""));
        LinearLayout line=null;
        final ImageView[] thumbs=new ImageView[count];
        for (int n=0;n<count;n++){
            if(n%2==0){
                line=Mint.box(this,false);
                photoLibraryList.addView(line,Mint.gap(this,-1,-2,0,10));
            } else line.addView(new View(this),dp(10),1);
            java.io.File file=photos[n];
            LinearLayout tile=Mint.box(this,true);
            tile.setBackground(Mint.surface(this,Mint.CARD,16));
            tile.setClipToOutline(true);
            tile.setFocusable(true);
            ImageView image=new ImageView(this);
            thumbs[n]=image;
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            tile.addView(image,-1,dp(Math.max(96,Math.min(182,
                    (getResources().getConfiguration().screenWidthDp-46)*3/8))));
            String when=new java.text.SimpleDateFormat("MM.dd   HH:mm",java.util.Locale.KOREA)
                    .format(new java.util.Date(file.lastModified()));
            TextView text=Mint.text(this,when,13,Mint.HINT,true);
            text.setGravity(Gravity.CENTER);
            tile.addView(text,-1,dp(38));
            tile.setContentDescription(when+" 안경 사진 메뉴");
            tile.setOnClickListener(v->photoMenu(file));
            line.addView(tile,Mint.lp(0,-2,1));
            if(n%2==0&&n==count-1){
                line.addView(new View(this),dp(10),1);
                line.addView(new View(this),Mint.lp(0,1,1));
            }
        }
        if (count>0) new Thread(()->{
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inSampleSize=8;
            for(int n=0;n<count && seq==libraryGeneration && !disposed;n++){
                int index=n;
                Bitmap thumb=BitmapFactory.decodeFile(photos[n].getAbsolutePath(),o);
                if(thumb!=null)main.post(()->{
                    if(!disposed && seq==libraryGeneration) thumbs[index].setImageBitmap(thumb);
                });
            }
        },"mint-gallery").start();
    }
    private volatile int libraryGeneration;

    private void photoMenu(java.io.File file) {
        new AlertDialog.Builder(this).setTitle("안경 사진")
                .setItems(new String[]{"크게 보기","AI 사진 설명 열기","휴대폰 갤러리에 저장","삭제"},(d,choice)->{
                    if(choice==0)openSavedOriginal(file.getName());
                    else if(choice==1)startActivity(new Intent(this,MainActivity.class)
                            .putExtra("feature",4).putExtra("saved_original",file.getName()));
                    else if(choice==2)saveLibraryPhotoToPhone(file);
                    else new AlertDialog.Builder(this).setTitle("사진 삭제")
                            .setMessage("이 사진을 앱 사진첩에서 삭제할까요?")
                            .setNegativeButton("취소",null)
                            .setPositiveButton("삭제",(dialog,which)->{
                                new Thread(()->{
                                    boolean ok=photoLibrary.delete(file.getName());
                                    main.post(()->{
                                        if(disposed)return;
                                        photoStatus.setText(ok?"사진을 삭제했어요.":"사진을 삭제하지 못했어요.");
                                        refreshPhotoLibrary();
                                    });
                                },"mint-delete").start();
                            }).show();
                }).show();
    }
    private void openSavedOriginal(String name) {
        final int token=photoGeneration;
        if(featureScreen==4)setPhotoBusy(true);
        new Thread(()->{
            try {
                byte[] jpg=photoLibrary.read(name);
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inSampleSize=4;
                Bitmap preview=BitmapFactory.decodeByteArray(jpg,0,jpg.length,opts);
                if(preview==null)throw new java.io.IOException();
                main.post(()->{
                    if (disposed || isFinishing())return;
                    if(featureScreen==7){ showPhotoFullscreen(jpg); return; }
                    if(token!=photoGeneration){setPhotoBusy(false);return;}
                    showPhoto(jpg,preview,false);
                    setPhotoBusy(false);
                    photoStatus.setText("사진첩에서 선택한 원본");
                    photoAnswerView.setText("아래 버튼을 누르면 이 사진을 설명할게요.");
                });
            } catch(Exception unavailable) {
                main.post(()->{
                    if(disposed)return;
                    if(featureScreen==4)setPhotoBusy(false);
                    photoStatus.setText("사진을 열 수 없어요.");
                });
            }
        },"mint-original").start();
    }

    /** User-initiated export of a stored JPEG to the public phone gallery.
     * Preserve the original bytes; never recompress or overwrite the private source.
     */
    private void saveLibraryPhotoToPhone(java.io.File file) {
        if (file == null || !file.isFile()) return;
        if (Build.VERSION.SDK_INT < 29) {
            // Storage Access Framework needs no broad write permission and gives the
            // user a choice of folder, including Downloads and Pictures.
            try {
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                create.addCategory(Intent.CATEGORY_OPENABLE);
                create.setType("image/jpeg");
                create.putExtra(Intent.EXTRA_TITLE, file.getName());
                pendingGalleryExportName = file.getName();
                startActivityForResult(create, EXPORT_PHOTO_REQUEST);
            } catch (Exception e) {
                Toast.makeText(this, "사진 저장 위치를 열지 못했어.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        new Thread(() -> {
            android.net.Uri uri = null;
            try {
                byte[] raw = photoLibrary.read(file.getName());
                if (raw == null || raw.length < 4) throw new java.io.IOException("사진 데이터 없음");
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, file.getName());
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/AI안경");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
                uri = getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new java.io.IOException("사진 저장소 열기 실패");
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException("저장 공간에 쓸 수 없음");
                    out.write(raw);
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, values, null, null);
                main.post(() -> Toast.makeText(this,
                        "갤러리의 AI안경 폴더에 저장했어.", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                if (uri != null) getContentResolver().delete(uri, null, null);
                main.post(() -> Toast.makeText(this,
                        "사진 저장 실패 · 저장 공간을 확인해 줘.", Toast.LENGTH_LONG).show());
            }
        }, "glasses-gallery-export").start();
    }

    private static final int EXPORT_PHOTO_REQUEST = 1902;
    private String pendingGalleryExportName;

    private void finishLegacyPhotoExport(Uri destination) {
        String selectedName = pendingGalleryExportName;
        pendingGalleryExportName = null;
        if (destination == null || selectedName == null) return;
        new Thread(() -> {
            try {
                byte[] bytes = photoLibrary.read(selectedName);
                try (java.io.OutputStream out = getContentResolver().openOutputStream(destination)) {
                    if (out == null) throw new java.io.IOException("저장 공간에 쓸 수 없음");
                    out.write(bytes);
                }
                main.post(() -> Toast.makeText(this,
                        "휴대폰에 사진을 저장했어.", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                main.post(() -> Toast.makeText(this,
                        "사진 저장에 실패했어.", Toast.LENGTH_LONG).show());
            }
        }, "glasses-gallery-export").start();
    }

    private android.app.Dialog photoViewer;
    private void showPhotoFullscreen(byte[] original) {
        if (original == null || disposed || isFinishing() || isDestroyed()) return;
        if (photoViewer != null && photoViewer.isShowing()) return;
        photoViewer = PhotoViewer.open(this, original);
    }

    private void showRequestedFeature() {
        switch (featureScreen) {
            case 0: showSplitAiScreen(); return;
            case 1: showSplitInterpretationScreen(); return;
            case 3: showSplitWatchSendScreen(); return;
            case 4: showSplitPhotoScreen(); return;
            case 6: showSettingsOrGallery(false); return;
            case 7: showSettingsOrGallery(true); return;
            default: break;
        }
        String[] labels = {"AI 대화", "대화 통역", "실시간 통역",
                "워치 전송", "AI 사진 설명", "안경 연결", "설정", "사진첩"};
        int screen = Math.max(0, Math.min(featureScreen, labels.length - 1));
        screenTitle.setText(labels[screen]);
        LinearLayout selectedPanel = null;
        if (screen == 1 || screen == 2) selectedPanel = translationPanel;
        else if (screen == 3) selectedPanel = outboundPanelRoot;
        else if (screen == 4 || screen == 7) selectedPanel = photosPanel;
        int firstSectionIndex = screenRoot.indexOfChild(translationPanel) - 1;
        int talkIndex = screenRoot.indexOfChild(talkButton);
        // The device selector lives within Settings, never in feature pages.
        // Keep each feature as one focused, uncluttered screen.
        View appHeader = screenRoot.getChildAt(screenRoot.indexOfChild(screenTitle) + 1);
        View appTagline = screenRoot.getChildAt(screenRoot.indexOfChild(screenTitle) + 2);
        for (int i = 0; i < screenRoot.getChildCount(); ++i) {
            View child = screenRoot.getChildAt(i);
            boolean visible = (child == screenBackButton || child == screenTitle || child == statusView);
            // AI conversation: never show BLE pairing, reconnect or diagnostic controls.
            if (screen == 0 && i >= talkIndex && i < firstSectionIndex) visible = true;
            if (child == appHeader || child == appTagline) visible = false;
            if (screen == 5 && child == settingsConnectionPanel) visible = true;
            // Watch Send accepts typed input; do not show unrelated microphone controls.
            if (screen == 0 && child == conversationView) visible = true;
            if (screen == 0 && child == statusView) visible = false;
            if (screen == 0 && child == textQuestionPanel) visible = false;
            if (screen == 0 && child == screenRoot.getChildAt(
                    screenRoot.indexOfChild(textQuestionPanel) - 1)) visible = true;
            if (selectedPanel != null) {
                int index = screenRoot.indexOfChild(selectedPanel);
                if (i == index || i == index - 1) visible = true;
            }
            if (screen == 6 && child == settingsConnectionPanel) visible = false;
            if (screen == 6) {
                for (LinearLayout panel : new LinearLayout[] {accountPanel, audioPanel, diagnosticsPanel}) {
                    int index = screenRoot.indexOfChild(panel);
                    if (i == index || i == index - 1) visible = true;
                }
            }
            child.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (selectedPanel != null) {
            selectedPanel.setVisibility(View.VISIBLE);
            View toggle = screenRoot.getChildAt(screenRoot.indexOfChild(selectedPanel) - 1);
            toggle.setVisibility(View.GONE);
        }
        if(screen==2){
            if(conversationModeButton!=null)conversationModeButton.setVisibility(View.GONE);
            if(broadcastModeButton!=null)broadcastModeButton.setVisibility(View.VISIBLE);
            for(View element:new View[]{translationInfo,incomingHelp,translationInput,incomingMicButton,
                    translationButton,translationResult,shareTranslationButton})element.setVisibility(View.GONE);
        }
    }

    private TextView mintLink, mintPhase, mintSource, mintTarget, mintTip, mintWatchStatus;
    private Mint.Wave mintWave;
    private Button interruptButton;
    private boolean photoSpeaking;

    private LinearLayout splitPage(String title) {
        LinearLayout page=Mint.box(this,true);
        Mint.edges(this,page,Mint.compact(this)?13:18,8);
        LinearLayout head=Mint.box(this,false);
        if(featureScreen==1){
            LinearLayout back=Mint.box(this,false);
            back.addView(Mint.tool(this,"back","뒤로 가기",v->finish()),dp(46),dp(46));
            TextView history=Mint.text(this,"기록",14,Mint.GREEN,true);
            history.setGravity(Gravity.CENTER);
            history.setContentDescription("통역 기록 열기");
            history.setOnClickListener(v->showHistory());
            back.addView(history,dp(48),dp(46));
            head.addView(back,dp(94),dp(46));
        }else head.addView(Mint.tool(this,"back","뒤로 가기",v->finish()),dp(46),dp(46));
        TextView text=Mint.text(this,title,19,Mint.TEXT,true);
        text.setGravity(Gravity.CENTER);
        Mint.single(text,15,20);
        head.addView(text,Mint.lp(0,dp(51),1));
        if(featureScreen==4)
            head.addView(Mint.tool(this,"picture","사진첩",v->{releaseHeldLink();Mint.open(this,7);}),dp(46),dp(46));
        else if(featureScreen==7)
            head.addView(Mint.tool(this,"refresh","사진 새로고침",v->refreshPhotoLibrary()),dp(46),dp(46));
        else if(featureScreen==1){
            Button packs=Mint.action(this,"언어팩","download",false);
            Mint.style(packs,"download",Mint.CARD,Mint.GREEN,14,9);
            packs.setContentDescription("언어팩 관리");
            packs.setOnClickListener(v->openPacks());
            head.addView(packs,dp(91),dp(46));
        }
        else if(featureScreen==3)head.addView(Mint.tool(this,"download","언어팩 관리",
                v->startActivity(new Intent(this,TravelActivity.class))),dp(46),dp(46));
        else head.addView(Mint.tool(this,"help","안경 버튼 안내",v->Mint.help(this)),dp(46),dp(46));
        page.addView(head,-1,dp(Mint.compact(this)?55:62));
        setContentView(page,new android.view.ViewGroup.LayoutParams(-1,-1));
        return page;
    }

    private LinearLayout pane(LinearLayout parent,boolean mine,float weight) {
        LinearLayout card=Mint.box(this,true);
        card.setPadding(dp(17),dp(15),dp(17),dp(14));
        card.setBackground(Mint.round(this,mine?Mint.SOFT:Mint.CARD,21));
        parent.addView(card,Mint.gap(this,-1,0,weight,11));
        return card;
    }

    private TextView caption(LinearLayout parent,String icon,String name,int color) {
        TextView title=Mint.label(this,icon,name,color);
        title.setMaxLines(1);
        parent.addView(title,-1,-2);
        return title;
    }

    private TextView reading(LinearLayout pane,TextView existing,String value,int sp) {
        TextView text=existing==null?Mint.text(this,value,sp,Mint.TEXT,true):existing;
        Mint.detach(text);
        text.setTextSize(sp);
        text.setIncludeFontPadding(false);
        text.setTextColor(Mint.TEXT);
        text.setBackgroundColor(Color.TRANSPARENT);
        text.setPadding(0,dp(3),0,dp(3));
        text.setLineSpacing(dp(4),1.04f);
        text.setVisibility(View.VISIBLE);
        ScrollView scroller=new ScrollView(this);
        scroller.addView(text,new ScrollView.LayoutParams(-1,-2));
        pane.addView(scroller,Mint.gap(this,-1,0,1,7));
        return text;
    }
    private void note(LinearLayout page,String value) {
        mintTip=Mint.text(this,value,13,Mint.HINT,false);
        mintTip.setGravity(Gravity.CENTER);
        Mint.single(mintTip,10,13);
        page.addView(mintTip,-1,dp(34));
    }
    private LinearLayout bar(LinearLayout inside) {
        LinearLayout strip=Mint.box(this,false);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(dp(6),dp(2),dp(6),dp(2));
        strip.setBackground(Mint.round(this,Mint.CARD,18));
        inside.addView(strip,-1,dp(58));
        return strip;
    }
    private void showSplitAiScreen() {
        LinearLayout page=splitPage("AI 대화");
        LinearLayout inside=Mint.body(page,338);
        LinearLayout status=Mint.box(this,false);
        mintLink=Mint.text(this,"●  안경 연결 확인 중",13,Mint.MUTED,true);
        status.addView(mintLink,Mint.lp(0,-2,1));
        mintPhase=Mint.label(this,"wave","대기 중",Mint.GREEN);
        mintPhase.setGravity(Gravity.CENTER);
        mintPhase.setBackground(Mint.round(this,Mint.SOFT,19));
        mintPhase.setPadding(dp(12),dp(6),dp(12),dp(6));
        status.addView(mintPhase,-2,-2);
        inside.addView(status,-1,dp(38));
        LinearLayout question=pane(inside,true,.33f);
        caption(question,"user","내 질문",Mint.GREEN);
        aiQuestionView=reading(question,null,lastQuestion,18);
        LinearLayout answer=pane(inside,false,.67f);
        caption(answer,"spark","AI 답변",Mint.HINT);
        aiAnswerView=reading(answer,null,lastAnswer,21);
        aiAnswerView.setOnClickListener(v->interruptReply());
        mintWave=new Mint.Wave(this);
        mintWave.setVisibility(View.GONE);
        answer.addView(mintWave,-1,dp(Mint.compact(this)?42:66));
        TextView guide=Mint.label(this,"help","안경 버튼 사용법",Mint.GREEN);
        guide.setGravity(Gravity.CENTER);
        guide.setOnClickListener(v->Mint.help(this));
        inside.addView(guide,-1,dp(49));
        LinearLayout actions=Mint.box(this,false);
        interruptButton=Mint.action(this,"끼어들기","mic",true);
        interruptButton.setOnClickListener(v->interruptReply());
        LinearLayout.LayoutParams ip=Mint.lp(0,-1,1.65f);
        ip.setMarginEnd(dp(10));
        actions.addView(interruptButton,ip);
        Mint.detach(talkButton);
        actions.addView(talkButton,Mint.lp(0,-1,1));
        page.addView(actions,-1,dp(56));
        note(page,"뒷버튼이나 ‘헤이 엘리스’로 불러 주세요.");
        renderTalk(PocketMode.IDLE,false);
    }
    private void interruptReply() {
        if(sharedDialogue) PocketMode.interrupt();
        else if(aiSpeechPlaying && canUseDialogue())onDialogueKey(false,false);
    }
    private void renderTalk(int phase,boolean connected) {
        if(mintPhase==null || featureScreen!=0) return;
        mintLink.setText(connected?"●  안경 연결됨":
                sharedDialogue && PocketMode.waitingForAudio()?"●  오디오 대기":"●  안경 연결 대기");
        mintLink.setTextColor(connected?Mint.GREEN:Mint.MUTED);
        boolean playing=phase==PocketMode.SPEAKING;
        boolean listening=phase==PocketMode.HEARING;
        boolean idle=phase==PocketMode.IDLE;
        talkButton.setText(idle?"AI 대화 시작":listening?"질문 끝내기":playing?"중지":"요청 중지");
        mintPhase.setText(idle?"대기 중":playing?"답변 중":listening?"듣는 중":phase==PocketMode.PHOTO?"촬영 중":"확인 중");
        mintWave.setVisibility(playing?View.VISIBLE:View.GONE);
        mintWave.playing(playing);
        interruptButton.setVisibility(playing?View.VISIBLE:View.GONE);
        boolean stop=!idle&&!listening;
        // Readiness can change while the phase stays IDLE (e.g. reconnect).
        // Keep the visible action and its actual click state under one owner.
        boolean enabled=sharedDialogue ? connected :
                oneButtonTalkActive || aiSpeechPlaying || closingQuestion || voiceCommandBusy ||
                aiRequestInProgress || (connected && !playbackInProgress);
        Mint.talkAction(talkButton,idle?"mic":listening?"check":"stop",enabled,stop,playing);
        mintTip.setText(playing?"새 질문은 ‘끼어들기’를 눌러 주세요.":listening?
                "질문이 끝나면 잠시 쉬어 주세요.":idle?"뒷버튼이나 ‘헤이 엘리스’로 불러 주세요.":"뒷버튼을 누르면 멈춰요.");
    }

    private void updateAiCards(String question, String answer) {
        if (aiQuestionView != null && question != null && !question.trim().isEmpty())
            aiQuestionView.setText(question);
        if (aiAnswerView != null && answer != null && !answer.trim().isEmpty())
            aiAnswerView.setText(answer);
    }

    /** Custom dark rounded language picker matching the rest of the controls. */
    private void styleLanguageSelector(Spinner selector) {
        selector.setBackground(rounded(Mint.CARD, dp(22)));
        selector.setPadding(dp(2), 0, dp(2), 0);
        selector.setGravity(Gravity.CENTER);
        selector.setPopupBackgroundDrawable(rounded(Mint.CARD, dp(12)));
        // Standard Android spinner rows are often black-on-white. Use readable
        // text colors for both the selected value and the dropdown choices.
        final android.widget.SpinnerAdapter original = selector.getAdapter();
        if (original instanceof ArrayAdapter) {
            final int count = original.getCount();
            final java.util.List<String> choices = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) choices.add(String.valueOf(original.getItem(i)) + "  ▾");
            int chosen = selector.getSelectedItemPosition();
            ArrayAdapter<String> styled = new ArrayAdapter<String>(
                    this, android.R.layout.simple_spinner_item, choices) {
                @Override public View getView(int position, View convertView,
                        android.view.ViewGroup parent) {
                    View view = super.getView(position, convertView, parent);
                    if (view instanceof TextView) {
                        ((TextView) view).setTextColor(Color.WHITE);
                        TextView label = (TextView) view;
                        label.setTextSize(16f);
                        label.setGravity(Gravity.CENTER);
                        label.setSingleLine(true);
                        label.setPadding(dp(2), 0, dp(2), 0);
                        label.setAutoSizeTextTypeUniformWithConfiguration(10, 16, 1,
                                android.util.TypedValue.COMPLEX_UNIT_SP);
                    }
                    return view;
                }
                @Override public View getDropDownView(int position, View convertView,
                        android.view.ViewGroup parent) {
                    View view = super.getDropDownView(position, convertView, parent);
                    if (view instanceof TextView) {
                        ((TextView) view).setTextColor(Color.WHITE);
                        ((TextView) view).setTextSize(16f);
                        view.setPadding(dp(14), dp(12), dp(14), dp(12));
                    }
                    return view;
                }
            };
            styled.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            selector.setAdapter(styled);
            if (chosen >= 0 && chosen < count) selector.setSelection(chosen);
        }
    }

    private void showSplitWatchSendScreen() {
        LinearLayout page=splitPage("워치 전송");
        LinearLayout inside=Mint.body(page,290);
        LinearLayout strip=bar(inside);
        TextView korean=Mint.text(this,"한국어",16,Mint.TEXT,true);
        korean.setGravity(Gravity.CENTER);
        strip.addView(korean,Mint.lp(0,-1,1));
        strip.addView(Mint.icon(this,"send",Mint.GREEN,23),dp(44),-1);
        Mint.detach(outboundLanguageSelector);
        styleLanguageSelector(outboundLanguageSelector);
        strip.addView(outboundLanguageSelector,Mint.lp(0,-1,1));
        LinearLayout upper=pane(inside,true,.46f);
        caption(upper,"user","내 문장",Mint.GREEN);
        Mint.detach(outboundInput);
        outboundInput.setTextSize(19f);
        outboundInput.setOnFocusChangeListener(null);
        outboundInput.setHint("현지어로 전할 말을 입력해 주세요.");
        outboundInput.setTextColor(Mint.TEXT);
        outboundInput.setHintTextColor(Mint.HINT);
        outboundInput.setGravity(Gravity.TOP|Gravity.START);
        outboundInput.setBackgroundColor(Color.TRANSPARENT);
        outboundInput.setMinLines(1);
        outboundInput.setPadding(0,dp(6),0,0);
        outboundInput.setLineSpacing(dp(5),1);
        upper.addView(outboundInput,Mint.lp(-1,0,1));
        LinearLayout lower=pane(inside,false,.54f);
        mintWatchStatus=caption(lower,"watch","워치에 표시할 문장",Mint.HINT);
        outboundResult.setText("번역한 문장이 여기에 표시돼요.");
        reading(lower,outboundResult,"",20);
        Mint.detach(outboundTranslationButton);
        outboundTranslationButton.setText("워치로 보내기");
        Mint.style(outboundTranslationButton,"send",Mint.GREEN,Mint.INK,17,22);
        page.addView(outboundTranslationButton,Mint.gap(this,-1,dp(56),0,12));
        LinearLayout footer=Mint.box(this,false);
        TextView hint=Mint.text(this,"“워치로 보내줘” · 오프라인은 Google 번역 사용",12,Mint.HINT,false);
        Mint.single(hint,10,12);
        footer.addView(hint,Mint.lp(0,-1,1));
        hint.setGravity(Gravity.CENTER_VERTICAL);
        Button times=Mint.action(this,"전송 시간",null,false);
        Mint.style(times,null,Mint.BG,Mint.GREEN,14,6);
        times.setContentDescription("최근 전송 시간 보기");
        times.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("최근 전송 시간").setMessage(WatchTiming.summary())
                .setPositiveButton("닫기",null)
                .setNeutralButton("기록 지우기",(dialog,which)->WatchTiming.clear()).show());
        footer.addView(times,dp(78),dp(48));
        page.addView(footer,-1,dp(48));
    }

    private void showSplitPhotoScreen() {
        LinearLayout page=splitPage("사진 설명");
        LinearLayout inside=Mint.body(page,420);
        LinearLayout row=Mint.box(this,false);
        Mint.detach(photoButton);
        Mint.detach(photoPickerButton);
        photoButton.setText("안경 촬영");
        photoPickerButton.setText("사진 선택");
        previewButton = new Button(this);
        previewButton.setText("빠른 설명");
        previewButton.setEnabled(photoSubscribed && isConnected);
        previewButton.setContentDescription("새 사진 한 장을 안경으로 촬영하고 블루투스로 설명");
        previewButton.setOnClickListener(v -> beginPhoto(true,false,true));
        Mint.style(previewButton,"camera",Mint.GREEN,Mint.INK,14,5);
        Mint.style(photoButton,"wifi",Mint.RAIL,Mint.TEXT,14,5);
        Mint.style(photoPickerButton,"picture",Mint.RAIL,Mint.TEXT,14,5);
        row.addView(previewButton,Mint.lp(0,-1,1));
        row.addView(new View(this),dp(6),1);
        row.addView(photoButton,Mint.lp(0,-1,1));
        row.addView(new View(this),dp(10),1);
        row.addView(photoPickerButton,Mint.lp(0,-1,1));
        inside.addView(row,-1,dp(50));

        android.widget.FrameLayout preview=new android.widget.FrameLayout(this);
        preview.setBackground(Mint.round(this,0xff121f28,20));
        preview.setClipToOutline(true);
        LinearLayout empty=Mint.box(this,true);
        empty.setGravity(Gravity.CENTER);
        empty.addView(Mint.icon(this,"camera",Mint.GREEN,36),dp(48),dp(48));
        TextView photoHint=Mint.text(this,"안경으로 찍거나 사진을 선택해 주세요.",14,Mint.HINT,false);
        photoHint.setGravity(Gravity.CENTER);
        photoHint.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        photoHint.setPadding(dp(12),0,dp(12),0);
        empty.addView(photoHint,-1,-2);
        preview.addView(empty,-1,-1);
        Mint.detach(photoPreview);
        photoPreview.setAdjustViewBounds(false);
        photoPreview.setMaxHeight(Integer.MAX_VALUE);
        photoPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photoPreview.setBackgroundColor(0xff0a1118);
        photoPreview.setVisibility(selectedJpeg==null?View.GONE:View.VISIBLE);
        photoPreview.setContentDescription("선택한 사진 크게 보기");
        preview.addView(photoPreview,-1,-1);
        inside.addView(preview,Mint.gap(this,-1,0,.62f,12));
        Mint.detach(photoStatus);
        photoStatus.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        photoStatus.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        photoStatus.setTextColor(Mint.HINT);
        photoStatus.setMaxLines(2);
        photoStatus.setText("빠른 설명은 새로 촬영해요 · 안경 촬영은 고화질");
        inside.addView(photoStatus,-1,dp(42));
        Mint.detach(photoWifiButton);
        Mint.style(photoWifiButton,"wifi",Mint.SOFT,Mint.GREEN,14,11);
        LinearLayout wifi=Mint.box(this,false);
        wifi.addView(photoWifiButton,Mint.lp(0,-1,1));
        fastPhotoToggle=new CheckBox(this);
        fastPhotoToggle.setText("빠른 전송");
        fastPhotoToggle.setTextSize(14);
        fastPhotoToggle.setTextColor(Mint.TEXT);
        fastPhotoToggle.setButtonTintList(android.content.res.ColorStateList.valueOf(Mint.GREEN));
        fastPhotoToggle.setChecked(getPreferences(MODE_PRIVATE).getBoolean("fast_photo",true));
        fastPhotoToggle.setOnCheckedChangeListener((b,on)->{
            if(!on)releaseHeldLink();
            getPreferences(MODE_PRIVATE).edit().putBoolean("fast_photo",on).apply();
        });
        wifi.addView(new View(this),dp(10),1);
        wifi.addView(fastPhotoToggle,-2,-1);
        inside.addView(wifi,-1,dp(48));
        LinearLayout lower=pane(inside,false,.38f);
        caption(lower,"spark","AI 설명",Mint.GREEN);
        String photoNote = getIntent().getStringExtra(EXTRA_PHOTO_NOTE);
        if (photoNote != null && !photoNote.isEmpty()) {
            photoAnswerView.setText(photoNote);
        } else {
            photoAnswerView.setText(PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true)
                    ? "안경 앞버튼은 블루투스 미리보기로 설명해요. ‘빠른 설명’이나 뒷버튼으로 “미리보기 찍어 줘”라고 하면 새로 한 장 찍어 설명해요. ‘안경 촬영’은 Wi-Fi 원본을 받아요."
                    : "설명을 들으려면 사진을 확인하고 아래 버튼을 눌러 주세요.");
        }
        reading(lower,photoAnswerView,"",17);
        Mint.detach(photoAnalyzeButton);
        photoAnalyzeButton.setText("이 사진 설명해 줘");
        photoAnalyzeButton.setVisibility(View.VISIBLE);
        photoAnalyzeButton.setEnabled(selectedJpeg!=null&&!visionInProgress);
        Mint.style(photoAnalyzeButton,"spark",Mint.GREEN,Mint.INK,17,18);
        page.addView(photoAnalyzeButton,Mint.gap(this,-1,dp(56),0,12));
        note(page,"설명할 사진은 Gemini에 보내며 폰에 자동 저장하지 않아요.");
        String saved=getIntent().getStringExtra("saved_original");
        if(saved!=null) openSavedOriginal(saved);
    }

    private void photoAudio(boolean playing) {
        if(featureScreen!=4 || photoAnalyzeButton==null)return;
        photoSpeaking=playing;
        photoAnalyzeButton.setText(playing?"설명 중지":"이 사진 설명해 줘");
        Mint.style(photoAnalyzeButton,playing?"stop":"spark",playing?Mint.STOP_BG:Mint.GREEN,
                playing?Mint.STOP:Mint.INK,17,18);
        photoAnalyzeButton.setEnabled(playing || (selectedJpeg!=null&&!previewOnly&&!photoBusy&&!visionInProgress));
    }

    private void renderOutputChoice(Button button,boolean selected){
        int text=selected?Mint.INK:Mint.TEXT;
        button.setSelected(selected);
        button.setTextColor(text);
        button.setBackground(Mint.surface(this,selected?Mint.GREEN:Mint.RAIL,16));
        Mint.mark(button,selected?"check":null,text,18);
    }

    // Keep independent choices: my words are public, their translation is private.
    private void showPaneOutput(boolean partner){
        partnerOutputSelected=partner;
        outputToGlasses=partner?partnerGlasses:myGlasses;
        renderOutputChoice(phoneOutputButton,!outputToGlasses);
        renderOutputChoice(glassesOutputButton,outputToGlasses);
        String pane=partner?"아래칸":"위칸";
        phoneOutputButton.setContentDescription(pane+" 번역을 폰으로 출력");
        glassesOutputButton.setContentDescription(pane+" 번역을 안경으로 출력");
    }

    private void selectOutput(boolean glasses){
        boolean changed=glasses!=outputToGlasses;
        if(partnerOutputSelected)partnerGlasses=glasses;
        else myGlasses=glasses;
        showPaneOutput(partnerOutputSelected);
        if(!changed || speechOutput==null || !speechOutput.hasUtterance())return;
        // Restart only the current translation. Never re-open a mic or re-translate.
        if(typed.action()==TypedTranslation.Action.STOP){
            readTranslation(typed.result(),direction.targetTag(),lastInterpretationLocal);
        }else if(conversationInterpretMode && !lastKoreanTranslation.isEmpty()){
            readTranslation(lastKoreanTranslation,partnerTurn?direction.sourceTag():direction.targetTag(),
                    lastInterpretationLocal);
        }
    }

    private void readTranslation(String value,String locale,boolean local){
        lastInterpretationLocal=local;
        speechOutput.interpret(value,java.util.Locale.forLanguageTag(locale),local,outputToGlasses);
    }

    private void setPaneEditing(boolean editing){
        EditText editor=interpretationSourceView;
        if(editor==null || inputMode==null)return;
        if(editing){
            pendingInterpretPermission=false;
            if(conversationInterpretMode || translationInProgress)stopConversationMode();
            if(typed.action()==TypedTranslation.Action.STOP){
                cancelDraft();
                setInterpretationButton(false);
            }
        }
        if(editing)showPaneOutput(false);
        editingPane=editing;
        inputMode.setText(editing?"입력 완료":"직접 입력");
        editor.setHint(direction.sourceName()+(editing?" 문장을 입력하세요":"로 말하려면 누르세요"));
        editor.setCursorVisible(editing);
        editor.setShowSoftInputOnFocus(editing);
        editor.setLongClickable(editing);
        android.view.inputmethod.InputMethodManager ime=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(editing){
            editor.setFocusableInTouchMode(true);
            editor.requestFocus();
            editor.selectAll();
            if(ime!=null)ime.showSoftInput(editor,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }else{
            if(editor.hasFocus() && ime!=null)ime.hideSoftInputFromWindow(editor.getWindowToken(),0);
            editor.clearFocus();
            editor.setFocusable(false);
        }
    }

    private void showSplitInterpretationScreen() {
        draftWork.allowCoreThreadTimeOut(true);
        LinearLayout page=splitPage("대화 통역");
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        LinearLayout inside=Mint.body(page,270);
        LinearLayout strip=bar(inside);
        Mint.detach(incomingLanguageSelector);
        styleLanguageSelector(incomingLanguageSelector);
        strip.addView(incomingLanguageSelector,Mint.lp(0,-1,1));
        ImageView swap=Mint.tool(this,"swap","두 언어와 통역 방향 맞바꾸기",v->changeDirection(direction.reversed()));
        swap.setColorFilter(Mint.GREEN);
        strip.addView(swap,dp(48),dp(48));
        targetLanguageSelector=new Spinner(this);
        strip.addView(targetLanguageSelector,Mint.lp(0,-1,1));
        interpreterStatus=Mint.text(this,"통역 준비 중",14,Mint.HINT,true);
        interpreterStatus.setGravity(Gravity.CENTER);
        Mint.single(interpreterStatus,11,14);
        interpreterStatus.setOnClickListener(v->openPacks());
        inside.addView(interpreterStatus,Mint.gap(this,-1,dp(33),0,5));
        LinearLayout original=pane(inside,true,.49f);
        original.setPadding(dp(15),dp(7),dp(10),dp(7));
        LinearLayout header=Mint.box(this,false);
        mintSource=Mint.label(this,"mic",direction.sourceName(),Mint.GREEN);
        View.OnClickListener myVoice=v->startPane(false,false);
        original.setOnClickListener(myVoice);
        mintSource.setOnClickListener(myVoice);
        Mint.single(mintSource,11,14);
        mintSource.setContentDescription("내 목소리로 통역 시작");
        header.addView(mintSource,Mint.lp(0,-1,1));
        inputMode=Mint.text(this,"직접 입력",14,Mint.GREEN,true);
        inputMode.setGravity(Gravity.CENTER);
        inputMode.setOnClickListener(v->setPaneEditing(!editingPane));
        header.addView(inputMode,dp(76),-1);
        clearSource=Mint.text(this,"×",23,Mint.HINT,true);
        clearSource.setGravity(Gravity.CENTER);
        clearSource.setContentDescription("입력한 문장 지우기");
        clearSource.setOnClickListener(v->interpretationSourceView.setText(""));
        clearSource.setVisibility(View.INVISIBLE);
        header.addView(clearSource,dp(44),-1);
        original.addView(header,-1,dp(42));
        EditText editor=new EditText(this);
        interpretationSourceView=editor;
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE |
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI |
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        editor.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1600)});
        editor.setHintTextColor(Mint.HINT);
        editor.setTextColor(Mint.TEXT);
        editor.setTextSize(19);
        editor.setGravity(Gravity.TOP|Gravity.START);
        editor.setBackgroundColor(Color.TRANSPARENT);
        editor.setPadding(0,0,dp(4),0);
        editor.setIncludeFontPadding(false);
        editor.setVerticalScrollBarEnabled(true);
        editor.setOnClickListener(v->{if(!editingPane)startPane(false,false);});
        original.addView(editor,Mint.lp(-1,0,1));
        setPaneEditing(false);
        LinearLayout translated=pane(inside,false,.51f);
        translated.setPadding(dp(15),dp(9),dp(15),dp(8));
        mintTarget=caption(translated,"mic",direction.targetName(),Mint.HINT);
        interpretationTargetView=reading(translated,null,"번역한 문장이 여기에 표시돼요.",21);
        View.OnClickListener listen=v->startPane(true,false);
        translated.setOnClickListener(listen);
        mintTarget.setOnClickListener(listen);
        interpretationTargetView.setOnClickListener(listen);
        ScrollView lower=(ScrollView)interpretationTargetView.getParent();
        lower.setFillViewport(true);
        lower.setOnClickListener(listen);
        mintTarget.setContentDescription("상대방의 말 한 문장 듣기");
        bindDirection();
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable value){
                if(!settingSource) editDraft(value.toString());
            }
        });
        LinearLayout outputs=Mint.box(this,false);
        phoneOutputButton=Mint.action(this,"폰으로 출력",null,false);
        glassesOutputButton=Mint.action(this,"안경으로 출력",null,false);
        phoneOutputButton.setOnClickListener(v->selectOutput(false));
        glassesOutputButton.setOnClickListener(v->selectOutput(true));
        outputs.addView(phoneOutputButton,Mint.lp(0,-1,1));
        outputs.addView(new View(this),dp(8),1);
        outputs.addView(glassesOutputButton,Mint.lp(0,-1,1));
        page.addView(outputs,Mint.gap(this,-1,dp(48),0,9));
        showPaneOutput(false);
        interpretationMainButton=Mint.action(this,"통역 시작","mic",true);
        interpretationMainButton.setOnClickListener(v->interpretationAction());
        page.addView(interpretationMainButton,Mint.gap(this,-1,dp(52),0,8));
        note(page,"말할 사람이 자기 칸을 눌러 주세요");
        setInterpretationButton(false);
    }

    private void showHistory(){
        if(historyDialog!=null)return;
        historyDialog=new HistoryDialog(this);
        historyDialog.setOnDismissListener(d->historyDialog=null);
        historyDialog.show();
    }

    private void openPacks(){
        stopConversationMode();
        startActivity(new Intent(this,TravelActivity.class));
    }

    private void readPacks(){
        if(interpreterStatus==null||!controlsVisible)return;
        final int id=++packRead;
        new Thread(()->{
            Set<String> installed;
            try{installed=Travel.installed();}catch(Exception unavailable){installed=null;}
            final Set<String> result=installed;
            main.post(()->{
                if(disposed || !controlsVisible || id!=packRead)return;
                languagePacks=result;
                renderInterpreterStatus();
            });
        },"interpret-packs").start();
    }

    private void renderInterpreterStatus(){
        if(interpreterStatus==null || disposed)return;
        boolean current=travelMic!=null || translationInProgress;
        boolean local=current?localSentence:Travel.local(this)||!gemini.hasKey()||
                !SpeechRecognizer.isRecognitionAvailable(this);
        String from=WatchLanguages.code(direction.from),to=WatchLanguages.code(direction.to);
        String missing=TravelPolicy.missing(languagePacks,from,to);
        String state=local?"오프라인":"온라인";
        String detail=languagePacks==null?"언어팩 확인":missing!=null?
                Travel.name(missing)+" 언어팩 필요":local?"저장한 언어팩 사용":"오프라인 준비됨";
        if(from.equals(to))detail="서로 다른 언어를 선택해 주세요";
        interpreterStatus.setText("●  "+state+"  ·  "+detail);
        interpreterStatus.setTextColor(missing!=null||from.equals(to)?Mint.PEACH:local?Mint.GREEN:Mint.HINT);
    }

    private void observeConnection(){
        if(interpreterStatus==null || interpretationNetwork!=null)return;
        readPacks();
        connectionChanged();
        android.net.ConnectivityManager manager=getSystemService(android.net.ConnectivityManager.class);
        interpretationNetwork=new android.net.ConnectivityManager.NetworkCallback(){
            private void update(){
                if(interpretationNetwork!=this || disposed)return;
                main.removeCallbacks(refreshConnection);
                main.postDelayed(refreshConnection,180L);
            }
            @Override public void onAvailable(android.net.Network n){update();}
            @Override public void onLost(android.net.Network n){update();}
            @Override public void onCapabilitiesChanged(android.net.Network n,android.net.NetworkCapabilities c){update();}
        };
        try{manager.registerDefaultNetworkCallback(interpretationNetwork,main);}
        catch(RuntimeException unavailable){interpretationNetwork=null;}
    }

    private void stopObservingConnection(){
        ++packRead;
        if(interpretationNetwork!=null){
            try{getSystemService(android.net.ConnectivityManager.class).unregisterNetworkCallback(interpretationNetwork);}
            catch(RuntimeException ignored){}
            interpretationNetwork=null;
        }
        main.removeCallbacks(refreshConnection);
        main.removeCallbacks(missingSpeech);
    }

    private void connectionChanged(){
        if(disposed||!controlsVisible||interpreterStatus==null)return;
        boolean online=Travel.online(this,false);
        boolean changed=lastConnection==null || lastConnection!=online;
        if(online && Boolean.FALSE.equals(lastConnection))Travel.reconnected();
        lastConnection=online;
        renderInterpreterStatus();
        if(!changed)return;
        if(!online && typed.action()==TypedTranslation.Action.WAIT){
            cancelDraft();
            main.postDelayed(translateDraft,TypedTranslation.DELAY_MS);
        }
        main.removeCallbacks(missingSpeech);
        switch(TravelPolicy.connectionChange(online,localSentence,translationInProgress,
                conversationInterpretMode && incomingRecognizer!=null,heardOnlineSpeech)){
            case RESTART_MIC:
                retryListening(false);
                break;
            case WAIT_FOR_RESULT:
                // Let the current recognizer return a complete sentence. Never translate a partial guess.
                main.postDelayed(missingSpeech,6000L);
                break;
            case RETRY_TEXT:
                // Discard late callbacks from the network attempt; the text is already available.
                ++translationAttempt;
                translationInProgress=false;
                localSentence=true;
                translateText();
                break;
            default:break;
        }
    }
    private void retryListening(boolean repeat){
        releaseIncomingRecognizer();
        if(!conversationInterpretMode||!controlsVisible)return;
        if(repeat && interpretationSourceView!=null)
            sourceHint("방금 한 문장을 다시 말해 주세요.");
        scheduleConversationIdle();
        listenAgain(350L);
    }

    private void setInterpretationButton(boolean active) {
        if(interpretationMainButton==null)return;
        TypedTranslation.Action action=typed.action();
        boolean stopping=active || action==TypedTranslation.Action.STOP;
        boolean waiting=!active && action==TypedTranslation.Action.WAIT;
        boolean retry=!active && action==TypedTranslation.Action.RETRY;
        String label=stopping?"통역 중지":waiting?"번역 중…":retry?"다시 번역":
                action==TypedTranslation.Action.PLAY?"번역문 읽기":"통역 시작";
        interpretationMainButton.setText(label);
        interpretationMainButton.setContentDescription(!active && action==TypedTranslation.Action.PLAY ?
                direction.targetName()+" 번역문 읽기":label);
        String icon=stopping?"stop":retry?"refresh":action==TypedTranslation.Action.MIC?"mic":"sound";
        Mint.talkAction(interpretationMainButton,icon,!waiting,stopping,false);
        if(mintTip!=null)mintTip.setText(active ?
                (partnerTurn?"아래칸 · "+direction.targetName():"위칸 · "+direction.sourceName())+" 한 문장 통역 중" :
                action==TypedTranslation.Action.STOP?"번역문 재생 중":
                action==TypedTranslation.Action.PLAY?"번역문을 읽거나 아래칸을 눌러 주세요":
                "말할 사람이 자기 칸을 눌러 주세요");
    }

    private void showSettingsOrGallery(boolean gallery) {
        LinearLayout page=splitPage(gallery?"사진첩":"설정");
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll,Mint.lp(-1,0,1));
        LinearLayout content=Mint.box(this,true);
        content.setPadding(0,dp(6),0,dp(14));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        if(gallery) {
            Mint.detach(photoWifiButton);
            Mint.style(photoWifiButton,"wifi",Mint.SOFT,Mint.GREEN,15,16);
            content.addView(photoWifiButton,-1,dp(50));
            Mint.detach(photoStatus);
            photoWifiButton.setText("안경에서 사진 골라 받기");
            photoStatus.setText("선택한 원본만 앱 사진첩에 저장해요. 안경에는 그대로 남아요.");
            photoStatus.setTextSize(13);
            photoStatus.setTextColor(Mint.HINT);
            content.addView(photoStatus,Mint.gap(this,-1,-2,0,10));
            Mint.detach(photoLibraryStatus);
            photoLibraryStatus.setTextSize(15);
            photoLibraryStatus.setTextColor(Mint.TEXT);
            content.addView(photoLibraryStatus,Mint.gap(this,-1,-2,0,19));
            Mint.detach(photoLibraryList);
            content.addView(photoLibraryList,Mint.gap(this,-1,-2,0,10));
            refreshPhotoLibrary();
            RecentActivityStore.record(this,7);
        } else {
            Mint.detach(statusView);
            statusView.setTextSize(14);
            statusView.setTextColor(Mint.GREEN);
            statusView.setPadding(dp(14),dp(13),dp(14),dp(13));
            statusView.setBackground(Mint.round(this,Mint.SOFT,17));
            content.addView(statusView,-1,-2);
            Button travel=Mint.action(this,"언어팩 관리","download",false);
            travel.setOnClickListener(v->startActivity(new Intent(this,TravelActivity.class)));
            content.addView(travel,Mint.gap(this,-1,dp(54),0,10));
            LinearLayout[] sections={settingsConnectionPanel,accountPanel,audioPanel,diagnosticsPanel};
            String[] icons={"bluetooth","key","sound","settings"};
            for(int i=0;i<sections.length;i++){
                LinearLayout section=sections[i];
                Button label=accordionHeaders.get(section);
                Mint.detach(label);
                Mint.detach(section);
                section.setVisibility(View.GONE);
                Mint.style(label,icons[i],Mint.CARD,Mint.TEXT,16,16);
                label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                Mint.mark(label,icons[i],Mint.GREEN,22);
                content.addView(label,Mint.gap(this,-1,dp(60),0,10));
                content.addView(section,Mint.gap(this,-1,-2,0,5));
            }
            TextView info=Mint.text(this,"주머니 모드는 홈에서 켜고 끌 수 있어요.",14,Mint.MUTED,false);
            content.addView(info,Mint.gap(this,-1,-2,0,16));
        }
        page.addView(Mint.nav(this,gallery?7:6),-1,-2);
    }

    @Override @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == EXPORT_PHOTO_REQUEST) {
            if (resultCode == RESULT_OK && data != null) finishLegacyPhotoExport(data.getData());
            else pendingGalleryExportName = null;
            return;
        }
        if (requestCode != PHOTO_PICK_REQUEST || resultCode != RESULT_OK ||
                data == null || data.getData() == null) return;
        if (disposed || photoBusy || visionInProgress || loadingPickedPhoto) return;
        Uri uri = data.getData();
        loadingPickedPhoto = true;
        setPhotoBusy(false);
        photoStatus.setTextColor(Mint.HINT);
        photoStatus.setText("선명한 사진 준비 중…");
        new Thread(() -> {
            try {
                PickedPhoto result = PickedPhoto.read(getContentResolver(),uri);
                main.post(() -> {
                    if (disposed || isFinishing()) { result.preview.recycle(); return; }
                    loadingPickedPhoto = false;
                    selectedJpeg = result.jpeg;
                    glassesSelection = bluetoothSelection = false;
                    previewOnly = retryCapture = false;
                    photoAnswerView.setVisibility(View.VISIBLE);
                    photoAnswerView.setText("아래 버튼을 누르면 사진을 설명해 줄게.");
                    photoPreview.setImageBitmap(result.preview);
                    photoPreview.setVisibility(View.VISIBLE);
                    photoWifiButton.setText(GET_ORIGINAL);
                    photoAnalyzeButton.setText("이 사진 설명해 줘");
                    photoAnalyzeButton.setVisibility(View.VISIBLE);
                    photoStatus.setText("설명용 사진 · " + result.width + "×" + result.height);
                    setPhotoBusy(false);
                });
            } catch (Exception | OutOfMemoryError unavailable) {
                main.post(() -> {
                    if (disposed || isFinishing()) return;
                    loadingPickedPhoto = false;
                    photoStatus.setText(selectedJpeg == null ? "사진을 열지 못했어. 다른 사진을 골라 줘." :
                            "새 사진을 열지 못했어. 이전 사진이 그대로 있어.");
                    setPhotoBusy(false);
                });
            }
        }, "picked-photo").start();
    }


    private boolean isVisualQuestion(String question) {
        return PocketControls.visualWords(question);
    }

    private boolean isConversationRequest(String question) {
        if (question == null) return false;
        String compact = question.replaceAll("[\\s?!？！.,]", "");
        return compact.contains("통역해줘") || compact.contains("대화통역시작");
    }

    private boolean isConversationStopRequest(String question) {
        if (question == null) return false;
        String compact = question.replaceAll("[\\s?!？！.,]", "");
        return compact.contains("통역그만") || compact.contains("통역종료");
    }

    private void captureForVoiceQuestion(String question, boolean alreadyCaptured) {
        if (disposed || !isConnected || writeCharacteristic == null) {
            log("사진 설명 실패: AI 안경 연결이 필요해.");
            if (speechOutput != null) speechOutput.speak("안경 연결을 확인해 줘.");
            return;
        }
        if (!gemini.hasKey() || visionInProgress) {
            log("Gemini 키가 없거나 이미 사진을 분석 중이야.");
            return;
        }
        if (photoBusy || !appForeground || !hasBluetoothPermission()) return;
        voicePhotoQuestion = question;
        voicePhotoPending = true;
        boolean quick = !alreadyCaptured && PocketControls.previewWords(question);
        conversationView.setText(alreadyCaptured || quick?"블루투스 미리보기 받는 중…":"안경 원본 확인 중…");
        beginPhoto(true, alreadyCaptured,quick);
        if (!photoBusy) { voicePhotoPending = false; voicePhotoQuestion = null; }
    }

    private void startPane(boolean partner,boolean keyCue){
        if(disposed || !controlsVisible || !appForeground)return;
        if(direction.from==direction.to){
            Toast.makeText(this,"서로 다른 언어를 선택해 주세요.",Toast.LENGTH_SHORT).show();
            return;
        }
        setPaneEditing(false);
        if(partner && (!isConnected || !glassesSubscribed || writeCharacteristic==null)){
            Toast.makeText(this,"안경 마이크 연결을 확인해 주세요.",Toast.LENGTH_SHORT).show();
            return;
        }
        pendingInterpretPermission=false;
        cancelDraft();
        stopConversationMode();
        typed.edit("");
        partnerTurn=partner;
        showPaneOutput(partner);
        partnerKeyCue=keyCue;
        startConversationMode(false);
    }

    private void startConversationMode(boolean broadcast) {
        if (conversationInterpretMode || disposed) return;
        if (featureScreen==1 && typed.action()!=TypedTranslation.Action.MIC) return;
        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingInterpretPermission=true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 111);
            log("마이크 권한을 허용하고 통역 시작을 다시 눌러 줘.");
            return;
        }
        saveDirection();
        conversationInterpretMode = true;
        broadcastInterpretMode = broadcast;
        scheduleConversationIdle();
        if (conversationModeButton != null)
            conversationModeButton.setText(broadcast ? "🗣 대화 통역 시작 (외국어 → 안경으로 한국어)" : "■ 대화 통역 종료");
        if (interpretationMainButton != null) {
            setInterpretationButton(true);
            interpretationMainButton.setContentDescription("통역 중지");
        }
        if (broadcastModeButton != null)
            broadcastModeButton.setText(broadcast ? "■ 실시간 통역 종료" : "📺 실시간 통역 시작 (주변 소리)");
        log((broadcast ? "TV·방송" : "대화") + " 통역 시작 · " +
                (partnerTurn?direction.sourceName():direction.targetName())+" 출력");
        if (incomingRecognizer == null && !translationInProgress) startIncomingRecognition();
    }

    private void stopConversationMode() {
        pendingInterpretPermission=false;
        ++conversationIdleGeneration;
        ++interpretationSession;
        ++translationAttempt;
        if (conversationInterpretMode && speechOutput != null) speechOutput.stop();
        if(partnerTurn){
            if(micActive)cancelActiveAiCapture();
            opusFrames.clear();
            if(mintTarget!=null)mintTarget.setText(direction.targetName());
        }
        partnerTurn=partnerKeyCue=false;
        translationInProgress = false;
        if (translationButton != null) translationButton.setEnabled(true);
        conversationInterpretMode = false;
        broadcastInterpretMode = false;
        if (conversationModeButton != null) conversationModeButton.setText("🗣 대화 통역 시작 (외국어 → 안경으로 한국어)");
        if (interpretationMainButton != null) setInterpretationButton(false);
        if (broadcastModeButton != null) broadcastModeButton.setText("📺 실시간 통역 시작 (주변 소리)");
        if(travelMic!=null){travelMic.cancel();travelMic=null;}
        if(mintSource!=null)mintSource.setText(direction.sourceName());
        if (incomingRecognizer != null) releaseIncomingRecognizer();
        renderInterpreterStatus();
    }

    private void appendConversationHistory(String foreign, String korean) {
        if (foreign == null || korean == null || !conversationInterpretMode) return;
        InterpretationHistory.add(this,broadcastInterpretMode ? "방송" :
                featureScreen==1 && !partnerTurn ? "나" : "상대방", foreign,
                partnerTurn?direction.sourceName():direction.targetName(), korean);
        RecentActivityStore.record(this, 1);
        if (interpretationSourceView != null && interpretationTargetView != null) {
            interpretationSources.setLength(0);
            interpretationTargets.setLength(0);
            interpretationSources.append(foreign.trim());
            interpretationTargets.append(korean.trim());
            setSource(partnerTurn?korean.trim():foreign.trim());
            interpretationTargetView.setText(partnerTurn?foreign.trim():korean.trim());
        }
        if (conversationHistoryView != null) {
            conversationHistoryView.setText(InterpretationHistory.read(this));
            conversationHistoryScroll.post(() -> conversationHistoryScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void handleRecognizedGlassesSpeech(String recognized, long captureEnd, int trailingMs) {
        handleRecognizedGlassesSpeech(recognized,captureEnd,trailingMs,"");
    }
    private void handleRecognizedGlassesSpeech(String recognized, long captureEnd, int trailingMs, String draft) {
        recognized = DialogueTranscript.clean(recognized);
        if (recognized.isEmpty()) { discardQuietInput(); return; }
        WakePhrase.Result wake = WakePhrase.parse(recognized);
        // The start/turn-completion cues already acknowledge the voice session.
        // Avoid repeated beeps for a single spoken question.
        String question = wake.invoked ? wake.command : recognized.trim();
        if (question.isEmpty()) {
            // A bare wake phrase requests the first question only.
            if (wake.invoked && canUseDialogue()) {
                playCallTone();
                startGlassesAiCapture(true);
            }
            return;
        }
        if (promptInput != null) promptInput.setText(question);
        updateAiCards(question, "");
        String compact = question.replaceAll("[\\s?!？！.,]", "");
        if (WatchCommand.unclear(question)) {
            watchCommand.clear();
            updateAiCards(question,WatchCommand.RETRY);
            if(speechOutput!=null)speechOutput.speak(WatchCommand.RETRY);
            return;
        }
        String outgoing=watchCommand.take(question,android.os.SystemClock.elapsedRealtime());
        if (outgoing!=null) {
            sendSpeechToWatch(WatchCommand.spokenSource(outgoing,
                    PocketMode.prefs(this).getString(PocketMode.WATCH_LANG,"ja")),captureEnd,trailingMs);
            return;
        }
        if (isConversationStopRequest(question)) {
            stopConversationMode();
            if (speechOutput != null) speechOutput.speak("통역을 종료했어.");
            return;
        }
        if (isConversationRequest(question)) {
            startConversationMode(false);
            return;
        }
        if (compact.contains("실시간통역") || compact.contains("방송통역")
                || compact.contains("티비통역")
                || compact.toLowerCase(java.util.Locale.ROOT).contains("tv통역")) {
            startConversationMode(true);
            return;
        }
        if (isVisualQuestion(question) || PocketControls.shutterWords(question) || PocketControls.previewWords(question)) {
            watchCommand.clear();
            captureForVoiceQuestion(PocketControls.shutterWords(question) ? PocketShot.PROMPT : question, false);
            return;
        }
        watchCommand.remember(question,android.os.SystemClock.elapsedRealtime());
        askGemini(question,draft);
    }

    private void pauseConversationIdle() {
        ++conversationIdleGeneration;
        conversationIdleDeadline = Long.MAX_VALUE; // Wait for translation and TTS to finish.
    }

    private void scheduleConversationIdle() {
        if (!conversationInterpretMode) return;
        conversationIdleDeadline = android.os.SystemClock.elapsedRealtime() + INTERPRET_IDLE_MS;
        final int generation = ++conversationIdleGeneration;
        main.postDelayed(() -> {
            if (conversationInterpretMode && generation == conversationIdleGeneration &&
                    android.os.SystemClock.elapsedRealtime() >= conversationIdleDeadline) {
                log("20초 무응답 · 통역을 중단하고 대기 모드로 전환했어.");
                stopConversationMode();
            }
        }, INTERPRET_IDLE_MS + 80L);
    }

    private void sendSpeechToWatch(String korean, long captureEnd, int trailingMs) {
        if (korean.isEmpty()) {
            log("보낼 이전 한국말이 없어. 먼저 한국어로 말해 줘.");
            if (speechOutput != null) speechOutput.speak("먼저 보낼 말을 해 줘.");
            return;
        }
        if (outboundInProgress) {
            log("워치 번역 요청 불가 · API 키 또는 다른 번역 진행 중");
            return;
        }
        String code = PocketMode.prefs(this).getString(PocketMode.WATCH_LANG,"ja");
        final int turn=dialogueGeneration;
        final long translating=android.os.SystemClock.elapsedRealtime();
        updateAiCards(korean,WatchLanguages.label(code)+"로 번역 중");
        outboundInProgress = true;
        outboundResult.setText("직전 한국말 번역 중: " + korean);
        new Thread(() -> {
            try {
                Travel.Text translation = Travel.outbound(this,gemini,korean,code);
                String translated = translation.value;
                main.post(() -> {
                    if (disposed || turn!=dialogueGeneration || !appForeground) return;
                    lastOutboundLocale=WatchLanguages.locale(code);
                    lastOutboundText = translated;
                    lastOutboundCode = code;
                    outboundInput.setText(korean);
                    outboundResult.setText(translated);
                    long sending=android.os.SystemClock.elapsedRealtime();
                    watchSpeechSender.speak(translated, code, (success, status) ->
                            main.post(() -> {
                                if(disposed || turn!=dialogueGeneration)return;
                                if(success && captureEnd>=0) WatchTiming.record(captureEnd,trailingMs,
                                        translating,sending,android.os.SystemClock.elapsedRealtime(),
                                        code,translation.offline,translation.card);
                                updateAiCards(korean,success?translated:status);
                                if(!success && speechOutput!=null)speechOutput.speak(status);
                            }));
                });
            } catch (Exception e) {
                main.post(() -> {
                    if(!disposed && turn==dialogueGeneration)updateAiCards(korean,Travel.error(e));
                });
            } finally {
                main.post(() -> { outboundInProgress = false; });
            }
        }, "m98-send-last-speech").start();
    }

    private void handleRecordedGlassesCommand(long captureEnd) {
        if (voiceCommandBusy || micActive || playbackInProgress) return;
        java.util.List<byte[]> frames = opusFrames.snapshot();
        if (frames.isEmpty()) { discardQuietInput(); return; }
        final int turn = dialogueGeneration;
        final boolean rear=rearInput;
        voiceCommandBusy = true;
        setControlsEnabled(isConnected);
        new Thread(() -> {
            try {
                OpusPcmDecoder.Result audio = OpusPcmDecoder.decode(frames);
                if(rear)audio=OpusPcmDecoder.withPlaybackGain(audio,2f);
                if (turn != dialogueGeneration || disposed) return;
                VoiceEndpointDetector.Window measured =
                        VoiceEndpointDetector.analyze(audio.pcm, audio.sampleRate, audio.channelCount, 0);
                if (measured == null || !measured.speech) {
                    main.post(() -> {
                        if (!disposed && turn == dialogueGeneration) discardQuietInput();
                    });
                    return;
                }
                if (turn != dialogueGeneration || disposed) return;
                RearTurn result=Travel.rear(this,gemini,audio,()->turn==dialogueGeneration && !disposed);
                String recognized=result.source;
                main.post(() -> {
                    if (!disposed && appForeground && turn == dialogueGeneration) {
                        if (recognized.isEmpty() || result.translated()) {
                            if(rear)updateAiCards("한국어 질문을 알아듣지 못했어.","AI 질문은 뒷버튼, 외국어 통역은 주머니 모드에서 터치해 줘.");
                            else discardQuietInput();
                            return;
                        }
                        log("음성 질문 인식 완료");
                        handleRecognizedGlassesSpeech(recognized,captureEnd,measured.quietMs,result.draft);
                    }
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (!disposed && turn == dialogueGeneration)
                        updateAiCards("목소리를 인식하지 못했어. 다시 말해 줘.",
                                rear && e instanceof java.io.IOException ? Travel.error(e) : "");
                });
            } finally {
                main.post(() -> {
                    if (turn != dialogueGeneration || disposed) return;
                    voiceCommandBusy = false;
                    resetTalkButton();
                });
            }
        }, "m98-voice-command").start();
    }

    private void describeSelectedPhoto() { describeSelectedPhoto(null); }
    private void describeSelectedPhoto(String spoken) {
        releaseHeldLink();
        byte[] captured = selectedJpeg;
        final boolean fromGlasses = glassesSelection, fromPreview=bluetoothSelection;
        if (captured == null || loadingPickedPhoto || visionInProgress || previewOnly || photoBusy) {
            log("먼저 사진을 선택하거나 안경 사진 복원을 완료해 줘.");
            return;
        }
        if (!gemini.hasKey()) {
            photoAnswerView.setText("사진을 설명하려면 먼저 Gemini 키를 설정해 줘.");
            log("사진은 업로드되지 않았어. Gemini 키부터 입력해야 해.");
            return;
        }
        final int visionTurn = dialogueGeneration;
        visionInProgress = true;
        if (featureScreen == 4) setPhotoBusy(photoBusy);
        photoAnswerView.setVisibility(View.VISIBLE);
        photoAnswerView.setText("사진을 살펴보는 중...");
        photoAnalyzeButton.setEnabled(false);
        photoStatus.setTextColor(Mint.HINT);
        photoStatus.setText("사진을 살펴보는 중...");
        String prompt = spoken != null ? spoken : promptInput == null ? "" : promptInput.getText().toString().trim();
        if (spoken != null && featureScreen != 4) selectedJpeg = null;
        new Thread(() -> {
            try {
                if (featureScreen == 0 && visionTurn != dialogueGeneration) return;
                String answer = fromPreview ? visionClient.describePreview(captured,prompt)
                        : fromGlasses ? visionClient.describeOriginal(captured,prompt)
                        : visionClient.describe(captured, prompt);
                main.post(() -> {
                    if (disposed || (featureScreen == 0 && visionTurn != dialogueGeneration)) return;
                    photoStatus.setText(fromPreview ? "블루투스 미리보기 · 설명 완료" : "설명 완료");
                    conversationView.setText("사진 분석: " + answer);
                    photoAnswerView.setText(answer);
                    if (featureScreen == 4) photoAnswerView.setVisibility(View.VISIBLE);
                    RecentActivityStore.record(this, 4);
                    if (speechOutput != null) speechOutput.speak(answer);
                });
            } catch (Exception ex) {
                String reason = ex.getMessage() == null ?
                        ex.getClass().getSimpleName() : ex.getMessage();
                main.post(() -> {
                    if (!disposed) {
                        photoStatus.setText("사진 분석 실패 · " + reason);
                        log("사진 분석 요청 종료: " + reason);
                    }
                });
            } finally {
                main.post(() -> {
                    visionInProgress = false;
                    if (featureScreen == 0 && !disposed) updateDialogueKeys();
                    if (!disposed && featureScreen == 4) setPhotoBusy(photoBusy);
                    if (photoAnalyzeButton != null)
                        photoAnalyzeButton.setEnabled(selectedJpeg != null);
                });
            }
        }, "m98-opt-in-vision").start();
    }

    /** User-triggered local health report. Never include raw audio, photos or API key. */
    private String makeDiagnosticReport() {
        StringBuilder report = new StringBuilder();
        report.append("AI안경 0.14.1 통합 진단\n");
        report.append("BLE MTU: ").append(negotiatedMtu).append('\n');
        report.append("Android SDK: ").append(Build.VERSION.SDK_INT).append('\n');
        report.append("Bluetooth 권한: ").append(hasBluetoothPermission() ? "허용" : "미허용").append('\n');
        report.append("BLE GATT: ").append(gatt != null ? "객체 존재" : "연결 없음").append('\n');
        report.append("안경 연결: ").append(isConnected ? "연결됨" : "미연결").append('\n');
        report.append("제어 명령: ").append(writeCharacteristic != null ? "준비됨" : "미준비").append('\n');
        report.append("안경 배터리: ").append(lastGlassesBattery < 0 ?
                "미확인" : lastGlassesBattery + "%").append('\n');
        report.append("오디오 패킷: ").append(audioPackets).append('\n');
        report.append("Opus 검증/오류: ").append(opusFrames.acceptedCount()).append('/')
                .append(opusFrames.rejectedCount()).append('\n');
        report.append("마이크 상태: ").append(micActive ? "활성" : "중지").append('\n');
        report.append("음성인식 권한: ").append(checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED ? "허용" : "미허용").append('\n');
        report.append("오프라인 음성인식: ");
        try {
            report.append(Build.VERSION.SDK_INT >= 31 &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(this) ?
                    "기기 엔진 확인됨(안경 PCM 인식 별도 검증 필요)" : "사용 불가 또는 미확인");
        } catch (Exception ex) {
            report.append("확인 실패");
        }
        report.append('\n');
        report.append("한국어 TTS: ").append(speechOutput != null && speechOutput.isReady() ?
                "준비됨" : "미준비").append('\n');
        report.append("Gemini 키: ").append(gemini != null && gemini.hasKey() ?
                "저장됨(값 표시 안 함)" : "없음/확인 불가").append('\n');
        report.append("재연결 설정: ").append(reconnectToggle != null &&
                reconnectToggle.isChecked() ? "ON" : "OFF").append('\n');
        report.append("사진 RX 패킷: ").append(photoPackets).append('\n');
        report.append("사진 선택: ").append(selectedJpeg != null ? "메모리에 있음" : "없음").append('\n');
        report.append("소리 출력 기기:\n").append(routeMonitor == null ? "미확인" :
                routeMonitor.describeOutputs());
        report.append("\n※ 통합 신기능은 실기기 확인 전이며, 호출어는 안경 펌웨어 변경 아님.");
        return report.toString();
    }

    private void playBufferedAudio() {
        if (micActive) {
            log("먼저 안경 마이크 종료 버튼을 눌러 주세요.");
            return;
        }
        if (playbackInProgress) return;
        java.util.List<byte[]> frames = opusFrames.snapshot();
        if (frames.isEmpty()) {
            log("재생할 음성이 없습니다. 먼저 마이크로 말해 주세요.");
            return;
        }
        int volumeIndex = volumeSelector == null ? 0 : volumeSelector.getSelectedItemPosition();
        final float gain = PLAYBACK_GAINS[Math.max(0, Math.min(volumeIndex, PLAYBACK_GAINS.length - 1))];
        playbackInProgress = true;
        setControlsEnabled(isConnected);
        log("오프라인 디코딩 시작: " + frames.size() + "프레임");
        new Thread(() -> {
            try {
                OpusPcmDecoder.Result decoded = OpusPcmDecoder.decode(frames);
                main.post(() -> log("Opus → PCM 성공: " + decoded.sampleRate + " Hz, "
                        + decoded.channelCount + "채널, " + decoded.pcm.length + "바이트"));
                OpusPcmDecoder.Result amplified = OpusPcmDecoder.withPlaybackGain(decoded, gain);
                main.post(() -> log("선택한 재생 증폭: " + gain + "배 (큰 소리는 자동 제한)"));
                OpusPcmDecoder.play(amplified);
                main.post(() -> log("재생 완료"));
            } catch (Exception error) {
                String message = error.getClass().getSimpleName() + ": " + error.getMessage();
                main.post(() -> log("디코딩/재생 실패: " + message));
            } finally {
                main.post(() -> {
                    playbackInProgress = false;
                    setControlsEnabled(isConnected);
                });
            }
        }, "m98-offline-opus-player").start();
    }

    /** Opt-in transcription of buffered glasses audio using the existing Gemini key.
     * Text is placed in the prompt box for review, not automatically sent as an AI question.
     */
    private void recognizeWithGemini() {
        if (micActive || playbackInProgress || geminiSpeechBusy) {
            log("녹음과 재생을 마친 뒤 음성 인식을 실행해 줘.");
            return;
        }
        if (!gemini.hasKey()) {
            log("Gemini API 키를 먼저 저장해 줘.");
            return;
        }
        java.util.List<byte[]> frames = opusFrames.snapshot();
        if (frames.isEmpty()) {
            log("안경 마이크로 말한 뒤 마이크 종료를 눌러 줘.");
            return;
        }
        geminiSpeechBusy = true;
        geminiRecognizeButton.setEnabled(false);
        log("클라우드 음성 인식 시작 · 사용자가 누른 이번 녹음만 Gemini로 전송");
        new Thread(() -> {
            try {
                OpusPcmDecoder.Result pcm = OpusPcmDecoder.decode(frames);
                String recognized = GeminiAudioTranscriber.transcribe(
                        gemini, pcm.pcm, pcm.sampleRate, pcm.channelCount,
                        stage -> main.post(() -> { if (!disposed) log("음성 진단 · " + stage); }));
                main.post(() -> {
                    if (disposed) return;
                    if (promptInput != null) promptInput.setText(recognized);
                    log("안경 음성 인식 성공: " + recognized);
                    if (conversationView != null)
                        conversationView.setText("인식한 말: " + recognized +
                                "\\n내용을 확인한 뒤 Gemini 질문 버튼을 눌러 줘.");
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (!disposed) log("Gemini 음성 인식 실패: " +
                            (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                });
            } finally {
                main.post(() -> {
                    geminiSpeechBusy = false;
                    if (geminiRecognizeButton != null) geminiRecognizeButton.setEnabled(true);
                });
            }
        }, "m98-opt-in-gemini-audio").start();
    }

    private void recognizeBufferedAudio() {
        recognizeBufferedAudio(false);
    }

    private void recognizeBufferedAudio(boolean useSystemEngine) {
        if (micActive || playbackInProgress) {
            log("먼저 마이크 종료 / 음성 재생 완료 후 실행해 주세요.");
            return;
        }
        if (transcriber != null && transcriber.isBusy()) {
            log("인식 진행 중");
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 111);
            log("음성인식 권한을 허용한 뒤 버튼을 다시 눌러 주세요.");
            return;
        }
        java.util.List<byte[]> frames = opusFrames.snapshot();
        if (frames.isEmpty()) {
            log("먼저 안경 마이크로 말하고 종료해 주세요.");
            return;
        }
        log((useSystemEngine ? "기본 엔진 음성인식 준비: " : "오프라인 음성인식 준비: ")
                + frames.size() + "프레임");
        recognizeButton.setEnabled(false);
        if (systemRecognizeButton != null) systemRecognizeButton.setEnabled(false);
        new Thread(() -> {
            try {
                OpusPcmDecoder.Result result = OpusPcmDecoder.decode(frames);
                boolean quiet = featureScreen == 0 && !VoiceEndpointDetector.containsSpeech(
                        result.pcm, result.sampleRate, result.channelCount, 0);
                main.post(() -> {
                    if (disposed) return;
                    if (quiet) {
                        discardQuietInput();
                        recognizeButton.setEnabled(true);
                        if (systemRecognizeButton != null) systemRecognizeButton.setEnabled(true);
                        return;
                    }
                    if (transcriber == null) {
                        transcriber = new LocalSpeechTranscriber(this,
                                new LocalSpeechTranscriber.Listener() {
                            @Override public void message(String message) { log(message); }
                            @Override public void recognized(String recognized) {
                                WakePhrase.Result phrase = WakePhrase.parse(recognized);
                                if (phrase.invoked) {
                                    playCallTone();
                                    log("호출어 감지: 헤이 엘리스");
                                    if (phrase.command.isEmpty()) {
                                        if (conversationView != null)
                                            conversationView.setText("헤이 엘리스 · 부른 것을 확인했어. 질문을 이어서 말해 줘.");
                                        if (speechOutput != null) speechOutput.speak("응, 듣고 있어.");
                                        return;
                                    }
                                }
                                String question = phrase.invoked ? phrase.command : recognized;
                                handleRecognizedGlassesSpeech(question,-1,-1);
                            }
                            @Override public void finished() {
                                if (recognizeButton != null) recognizeButton.setEnabled(true);
                                if (systemRecognizeButton != null) systemRecognizeButton.setEnabled(true);
                            }
                        });
                    }
                    transcriber.start(result.pcm, result.sampleRate, result.channelCount, useSystemEngine);
                });
            } catch (Exception e) {
                main.post(() -> {
                    log("음성인식용 Opus 디코딩 실패: " + e.getMessage());
                    recognizeButton.setEnabled(true);
                    if (systemRecognizeButton != null) systemRecognizeButton.setEnabled(true);
                });
            }
        }, "m98-stt-decode").start();
    }

    /** User opt-in: recorded glasses Korean -> Gemini ASR -> translation -> Watch TTS. */
    private void speakRecordedGlassesOnWatch() {
        if (glassesToWatchBusy || outboundInProgress || micActive || playbackInProgress) {
            log("안경 마이크 녹음을 종료한 뒤 실행해 줘.");
            return;
        }
        if (!gemini.hasKey()) {
            log("Gemini API 키를 먼저 저장해 줘.");
            return;
        }
        java.util.List<byte[]> frames = opusFrames.snapshot();
        if (frames.isEmpty()) {
            log("먼저 개발자 테스트에서 안경 마이크로 한국어를 녹음해 줘.");
            return;
        }
        final String[] codes = WatchLanguages.CODES;
        int choice = outboundLanguageSelector.getSelectedItemPosition();
        if (choice < 0 || choice >= codes.length) return;
        final String language = codes[choice];
        glassesToWatchBusy = true;
        glassesToWatchButton.setEnabled(false);
        outboundResult.setText("안경 녹음 → 한국어 음성인식 → " +
                outboundLanguageSelector.getSelectedItem() + " 번역 중...");
        new Thread(() -> {
            try {
                OpusPcmDecoder.Result audio = OpusPcmDecoder.decode(frames);
                String recognized = GeminiAudioTranscriber.transcribe(
                        gemini, audio.pcm, audio.sampleRate, audio.channelCount,
                        stage -> main.post(() -> { if (!disposed) log("워치 통역 음성 진단 · " + stage); }));
                String translated = gemini.translateForSpeaking(recognized, language);
                main.post(() -> {
                    if (disposed) return;
                    outboundInput.setText(recognized);
                    outboundResult.setText(translated);
                    lastOutboundText = translated;
                    lastOutboundCode = language;
                    log("안경 음성 인식: " + recognized);
                    watchSpeechSender.speak(translated, language, (success, status) ->
                            main.post(() -> { if (!disposed) log(status); }));
                });
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                main.post(() -> {
                    if (!disposed) {
                        outboundResult.setText("안경 음성 → 워치 통역 실패: " + msg);
                        log("통역 실패: " + msg);
                    }
                });
            } finally {
                main.post(() -> {
                    glassesToWatchBusy = false;
                    if (glassesToWatchButton != null) glassesToWatchButton.setEnabled(true);
                });
            }
        }, "m98-glasses-to-watch-translation").start();
    }

    private void translateAndSpeakOutbound() {
        if (outboundInProgress) return;
        final long translating=android.os.SystemClock.elapsedRealtime();
        String source = outboundInput.getText().toString().trim();
        if (source.isEmpty()) {
            outboundResult.setText("말하고 싶은 한국어 문장을 먼저 입력해 줘.");
            return;
        }
        final String[] codes = WatchLanguages.CODES;
        final int choice = outboundLanguageSelector.getSelectedItemPosition();
        if (choice < 0 || choice >= codes.length) return;
        final String code = codes[choice];
        final java.util.Locale locale = WatchLanguages.locale(code);
        outboundInProgress = true;
        lastOutboundText = "";
        outboundTranslationButton.setEnabled(false);
        if(mintWatchStatus!=null)mintWatchStatus.setText("현지어로 번역 중");
        outboundResult.setText(featureScreen == 3 ? "번역해서 워치로 보내는 중..." : "번역 중...");
        new Thread(() -> {
            try {
                Travel.Text translation = Travel.outbound(this,gemini,source,code);
                String result = translation.value;
                main.post(() -> {
                    if (disposed) return;
                    lastOutboundText = result;
                    lastOutboundCode = code;
                    lastOutboundLocale = locale;
                    outboundResult.setText(result);
                    if (featureScreen == 3) {
                        long sending=android.os.SystemClock.elapsedRealtime();
                        watchSpeechSender.speak(result, code, (success, status) ->
                                main.post(() -> {
                                    if (success) WatchTiming.record(-1,-1,translating,sending,
                                            android.os.SystemClock.elapsedRealtime(),
                                            code,translation.offline,translation.card);
                                    if (disposed) return;
                                    if (success) RecentActivityStore.record(this, 3);
                                    if(mintWatchStatus!=null)
                                        mintWatchStatus.setText(success?(translation.offline?"Google 번역 · 워치 수신 확인":"워치 수신 확인"):"워치 수신 확인 안 됨");
                                    outboundResult.setText(success ? result : result + "\n\n" + status);
                                }));
                    } else if (speechOutput != null) {
                        speechOutput.speakInLanguage(result, locale);
                    }
                });
            } catch (Exception error) {
                String reason = error.getMessage() == null ?
                        error.getClass().getSimpleName() : error.getMessage();
                main.post(() -> {
                    if (!disposed) {
                        if(mintWatchStatus!=null)mintWatchStatus.setText("번역 상태 확인");
                        outboundResult.setText(Travel.error(error));
                    }
                });
            } finally {
                main.post(() -> {
                    outboundInProgress = false;
                    if (outboundTranslationButton != null) outboundTranslationButton.setEnabled(true);
                });
            }
        }, "m98-outbound-translation").start();
    }

    /** One foreground utterance. The partner pane uses the glasses BLE stream. */
    private void startIncomingRecognition() {
        if(featureScreen==1 && (!conversationInterpretMode || !appForeground || !controlsVisible))return;
        if (conversationInterpretMode && android.os.SystemClock.elapsedRealtime() >= conversationIdleDeadline) {
            log("20초 동안 추가 외국어가 없어 통역 대기 모드로 전환");
            stopConversationMode();
            return;
        }
        if (incomingRecognizer != null || translationInProgress) {
            log("이전 통역을 완료하거나 음성인식이 끝난 뒤 다시 시도해 줘.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 111);
            log("마이크 권한 허용 뒤 통역 버튼을 다시 눌러 줘.");
            return;
        }
        if(travelMic!=null)return;
        if(partnerTurn){startPartnerMic();return;}
        localSentence=Travel.local(this)||!gemini.hasKey()||!SpeechRecognizer.isRecognitionAvailable(this);
        renderInterpreterStatus();
        if(localSentence){startLocalSentence();return;}
        int index = incomingLanguageSelector.getSelectedItemPosition();
        String lang = targetLanguageSelector != null ? direction.sourceTag() :
                InterpretationDirection.LOCALES[Math.max(0, Math.min(index, InterpretationDirection.LOCALES.length - 1))];
        final int session = interpretationSession;
        try {
            final SpeechRecognizer recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            incomingRecognizer = recognizer;
            heardOnlineSpeech=false;
            if(mintSource!=null)mintSource.setText(direction.sourceName()+" · 듣는 중");
            incomingMicButton.setEnabled(false);
            incomingMicButton.setText("🎙 듣는 중… 한 문장 말해 주세요");
            translationResult.setText("상대방 음성 기다리는 중 · " + lang);
            recognizer.setRecognitionListener(new RecognitionListener() {
                private boolean current() {
                    return !disposed && session == interpretationSession && incomingRecognizer == recognizer;
                }
                @Override public void onReadyForSpeech(Bundle params) { log("상대방 음성인식 준비됨: " + lang); }
                @Override public void onBeginningOfSpeech() {
                    if (!current()) return;
                    heardOnlineSpeech=true;
                    if (conversationInterpretMode) pauseConversationIdle();
                }
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    if(!current() || Travel.online(MainActivity.this,false))return;
                    main.removeCallbacks(missingSpeech);
                    main.postDelayed(missingSpeech,1600L);
                }
                @Override public void onError(int error) {
                    if (!current()) return;
                    boolean online=Travel.online(MainActivity.this,false);
                    if(!online || error==SpeechRecognizer.ERROR_NETWORK || error==SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error==SpeechRecognizer.ERROR_SERVER || error==12 || error==13){
                        if(online)Travel.weak();
                        retryListening(heardOnlineSpeech);
                        renderInterpreterStatus();
                        return;
                    }
                    releaseIncomingRecognizer();
                    if (conversationInterpretMode && conversationIdleDeadline == Long.MAX_VALUE)
                        scheduleConversationIdle();
                    if (interpretationSourceView != null && interpretationSources.length() == 0)
                        sourceHint("음성을 인식하지 못했어. 다시 말해 줘.");
                    log("상대방 음성인식 오류 " + error);
                    if (conversationInterpretMode) listenAgain(2200L);
                }
                @Override public void onResults(Bundle results) {
                    if (!current()) return;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    releaseIncomingRecognizer();
                    if (matches == null || matches.isEmpty() || matches.get(0).trim().isEmpty()) {
                        if (conversationInterpretMode && conversationIdleDeadline == Long.MAX_VALUE)
                            scheduleConversationIdle();
                        if (conversationInterpretMode) listenAgain(1200L);
                        return;
                    }
                    String spoken = matches.get(0).trim();
                    if (conversationInterpretMode) pauseConversationIdle();
                    translationInput.setText(spoken);
                    if (interpretationSourceView != null) setSource(spoken);
                    log("상대방 말 인식됨 · " + direction.targetName() + " 통역 시작");
                    translateText();
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            incomingRecognizer.startListening(intent);
        } catch (Exception e) {
            releaseIncomingRecognizer();
            Travel.weak();
            if(conversationInterpretMode)listenAgain(450L);
        }
    }

    // Recognition and status messages must never trigger the keyboard translation path.
    private void sourceHint(String hint) {
        setSource("");
        interpretationSourceView.setHint(hint);
    }
    private void setSource(String value) {
        if(interpretationSourceView==null)return;
        settingSource=true;
        try {
            interpretationSourceView.setText(value);
            clearSource.setVisibility(value.isEmpty()?View.INVISIBLE:View.VISIBLE);
        } finally { settingSource=false; }
    }

    private void cancelDraft(){
        main.removeCallbacks(translateDraft);
        draftWork.getQueue().clear();
        if(typed.action()==TypedTranslation.Action.STOP && speechOutput!=null)speechOutput.stop();
        typed.invalidate();
    }

    private void editDraft(String value) {
        if(disposed)return;
        if(conversationInterpretMode || translationInProgress)stopConversationMode();
        pendingInterpretPermission=false;
        cancelDraft();
        typed.edit(value);
        showPaneOutput(false);
        interpretationSourceView.setHint(direction.sourceName()+(editingPane?" 문장을 입력하세요":"로 말하려면 누르세요"));
        clearSource.setVisibility(value.isEmpty()?View.INVISIBLE:View.VISIBLE);
        mintSource.setText(direction.sourceName());
        mintTarget.setText(direction.targetName());
        boolean empty=typed.source().isEmpty();
        interpretationTargetView.setText(empty?"번역한 문장이 여기에 표시돼요.":"번역 중…");
        setInterpretationButton(false);
        if(!empty && controlsVisible)main.postDelayed(translateDraft,TypedTranslation.DELAY_MS);
    }

    private void translateDraft(){
        if(disposed || !controlsVisible || conversationInterpretMode ||
                typed.action()!=TypedTranslation.Action.WAIT)return;
        final long ticket=typed.ticket();
        final String input=typed.source();
        final String from=WatchLanguages.code(direction.from), to=WatchLanguages.code(direction.to);
        final boolean local=Travel.local(this)||!gemini.hasKey();
        draftWork.execute(()->{
            if(!typed.current(ticket))return;
            try {
                String phrase=TypedTranslation.travelPhrase(input,from,to);
                Travel.Text result=phrase!=null ? new Travel.Text(phrase,false,true)
                        : Travel.translate(this,gemini,input,from,to,local,()->typed.current(ticket));
                main.post(()->{
                    if(disposed || !controlsVisible || !typed.complete(ticket,result.value,local||result.offline||result.card))return;
                    interpretationTargetView.setText(typed.result().isEmpty()?"번역 결과가 없어요.":typed.result());
                    mintTarget.setText(direction.targetName()+(result.card?" · 여행 문장":result.offline?" · 기기 번역":""));
                    setInterpretationButton(false);
                });
            } catch(Exception error){
                main.post(()->{
                    if(disposed || !controlsVisible || !typed.complete(ticket,null,false))return;
                    interpretationTargetView.setText(Travel.error(error));
                    setInterpretationButton(false);
                });
            }
        });
    }

    private void interpretationAction(){
        if(conversationInterpretMode){stopConversationMode();return;}
        switch(typed.action()){
            case MIC:
                startPane(false,false);
                break;
            case RETRY: editDraft(typed.source());break;
            case PLAY:
                if(speechOutput==null || !speechOutput.isReady()){
                    Toast.makeText(this,"음성 준비 중이에요. 잠시 후 다시 눌러 주세요.",Toast.LENGTH_SHORT).show();
                    return;
                }
                setPaneEditing(false);
                if(!typed.play())return;
                readTranslation(typed.result(),direction.targetTag(),typed.local()||Travel.local(this));
                if(!speechOutput.hasUtterance())typed.stop();
                break;
            case STOP:
                if(speechOutput!=null)speechOutput.stop();
                typed.stop();
                break;
            default: break;
        }
        setInterpretationButton(conversationInterpretMode);
    }

    private void onInterpreterKey(GlassesControls.Event event){
        if(event==GlassesControls.Event.MIC_END){
            if(partnerTurn && micActive)checkMicEnd();
            return;
        }
        if(event!=GlassesControls.Event.REAR_KEY)return;
        // A waiting upper microphone should hand off to the partner in one press.
        boolean busy=partnerTurn || translationInProgress || (speechOutput!=null && speechOutput.hasUtterance());
        PocketControls.Step step=physicalKeys.key(event,android.os.SystemClock.elapsedRealtime(),busy,micActive,false);
        if(step==PocketControls.Step.LISTEN)startPane(true,true);
        else if(step==PocketControls.Step.STOP){
            cancelDraft();
            stopConversationMode();
        }
    }

    private void partnerError(String message){
        stopConversationMode();
        if(mintTip!=null)mintTip.setText(message);
    }

    // Same BLE frame buffer and end detector as AI questions, without the AI command path.
    private void startPartnerMic(){
        if(micActive || !conversationInterpretMode || !controlsVisible)return;
        if(!glassesSubscribed || !isConnected || !hasBluetoothPermission()){
            partnerError("안경 마이크 연결을 확인해 주세요.");
            return;
        }
        localSentence=Travel.local(this)||!gemini.hasKey();
        mintSource.setText(direction.sourceName());
        mintTarget.setText(direction.targetName()+" · 안경 연결 중");
        shortInputWindow=false;
        dialogueMicStartedAt=android.os.SystemClock.elapsedRealtime();
        opusFrames.startQuestion();
        captureStart.reset(true);
        userStoppedMic=false;
        micActive=oneButtonTalkActive=true;
        armMicSafetyStop();
        final int mic=micSessionGeneration;
        if(partnerKeyCue){
            playCallTone();
            main.postDelayed(()->{if(listening(mic))requestPartnerMic(mic);},180L);
        }else requestPartnerMic(mic);
    }

    private void requestPartnerMic(int mic){
        if(opusFrames.acceptedCount()==0 && !sendCommand(new byte[]{0x57,0},"상대방 음성 듣기")){
            partnerError("안경 마이크를 열지 못했어요.");
            return;
        }
        startAutomaticEndpointCheck();
        main.postDelayed(()->{
            if(listening(mic) && opusFrames.acceptedCount()<10)
                partnerError("안경 음성이 들어오지 않아요. 다시 눌러 주세요.");
        },2600L);
    }

    private void finishPartnerMic(boolean ended){
        micActive=oneButtonTalkActive=false;
        userStoppedMic=true;
        ++micSessionGeneration;
        if(!ended)sendCommand(new byte[]{0x56,0},"상대방 음성 종료");
        pauseConversationIdle();
        mintTarget.setText(direction.targetName()+" · 음성 확인 중");
        final int session=interpretationSession;
        final String code=WatchLanguages.code(direction.to);
        final java.util.List<byte[]> frames=opusFrames.snapshot();
        opusFrames.clear();
        new Thread(()->{
            try{
                OpusPcmDecoder.Result audio=OpusPcmDecoder.withPlaybackGain(OpusPcmDecoder.decode(frames),2f);
                if(session!=interpretationSession)return;
                String text=VoiceEndpointDetector.containsSpeech(audio.pcm,audio.sampleRate,audio.channelCount,0)
                        ? OfflineVoice.recognize(getApplicationContext(),audio.pcm,audio.sampleRate,audio.channelCount,code):"";
                main.post(()->{
                    if(session!=interpretationSession || disposed || !controlsVisible || !partnerTurn)return;
                    if(text.isEmpty()){partnerError("상대방의 말을 다시 들려주세요.");return;}
                    mintTarget.setText(direction.targetName());
                    interpretationTargetView.setText(text);
                    translationInput.setText(text);
                    translateText();
                });
            }catch(Exception error){
                main.post(()->{
                    if(session==interpretationSession && !disposed)
                        partnerError("안경 음성을 인식하지 못했어요. 다시 눌러 주세요.");
                });
            }
        },"m98-partner").start();
    }

    private void startLocalSentence(){
        final int session=interpretationSession;
        final String code=WatchLanguages.code(direction.from);
        final TravelMic mic=new TravelMic();travelMic=mic;
        mic.start(getApplicationContext(),code,new TravelMic.Listener(){
            boolean current(){return !disposed&&appForeground&&session==interpretationSession&&travelMic==mic;}
            public void ready(){main.post(()->{
                if(current()&&mintSource!=null)mintSource.setText(direction.sourceName()+" · 기기에서 듣는 중");
            });}
            public void speechStarted(){main.post(()->{
                if(current())pauseConversationIdle();
            });}
            public void recognizing(){main.post(()->{
                if(!current())return;
                pauseConversationIdle();
                if(mintSource!=null)mintSource.setText(direction.sourceName()+" · 받아쓰는 중");
            });}
            public void result(String value,String error){main.post(()->{
                if(!current())return;
                travelMic=null;
                if(mintSource!=null)mintSource.setText(direction.sourceName());
                if(error!=null){
                    stopConversationMode();if(interpretationSourceView!=null)sourceHint(error);return;
                }
                if(value.isEmpty()){
                    if(conversationIdleDeadline==Long.MAX_VALUE)scheduleConversationIdle();
                    if(conversationInterpretMode)listenAgain(450L);return;
                }
                pauseConversationIdle();
                translationInput.setText(value);
                if(interpretationSourceView!=null)setSource(value);
                translateText();
            });}
        });
    }
    private void releaseIncomingRecognizer() {
        main.removeCallbacks(missingSpeech);
        heardOnlineSpeech=false;
        if(mintSource!=null)mintSource.setText(direction.sourceName());
        if (incomingRecognizer != null) {
            SpeechRecognizer previous = incomingRecognizer;
            incomingRecognizer = null;
            previous.cancel();
            previous.destroy();
        }
        if (incomingMicButton != null) {
            incomingMicButton.setEnabled(true);
            incomingMicButton.setText("🎤 상대방 음성 듣고 한국어로 통역 (한 문장)");
        }
    }

    private void translateText() {
        if (translationInProgress) return;
        String input = translationInput.getText().toString().trim();
        if (input.isEmpty()) {
            translationResult.setText("먼저 외국어 문장을 입력해 줘.");
            return;
        }
        final boolean partner=partnerTurn;
        final InterpretationDirection turn=partner?direction.reversed():direction;
        final String from=WatchLanguages.code(turn.from), to=WatchLanguages.code(turn.to);
        final int attempt=++translationAttempt;
        localSentence=localSentence || Travel.local(this) || !gemini.hasKey();
        final boolean stay=localSentence;
        translationInProgress = true;
        renderInterpreterStatus();
        lastKoreanTranslation = "";
        if (shareTranslationButton != null) shareTranslationButton.setEnabled(false);
        translationButton.setEnabled(false);
        final int session = interpretationSession;
        final String targetName = turn.targetName();
        final String targetLocale = turn.targetTag();
        translationResult.setText(targetName + " 번역 요청 중...");
        if(partner)mintSource.setText(targetName+" · 번역 중…");
        else if (interpretationTargetView != null) interpretationTargetView.setText("번역 중…");
        new Thread(() -> {
            try {
                Travel.Text output=Travel.translate(this,gemini,input,from,to,stay,()->attempt==translationAttempt);
                String translated=output.value;
                main.post(() -> {
                    if (disposed || session != interpretationSession || attempt!=translationAttempt) return;
                    translationResult.setText(translated);
                    if(partner)mintSource.setText(targetName);
                    else{
                        if(interpretationTargetView!=null)interpretationTargetView.setText(translated);
                        if(mintTarget!=null)mintTarget.setText(targetName+(output.card?" · 여행 문장":output.offline?" · Google 번역":""));
                    }
                    lastKoreanTranslation = translated;
                    appendConversationHistory(input, translated);
                    if (shareTranslationButton != null) shareTranslationButton.setEnabled(true);
                    if (!interpretationMuted && speechOutput != null && speechOutput.isReady()) {
                        if(featureScreen==1)readTranslation(translated,targetLocale,output.offline||output.card||stay);
                        else speechOutput.speakInLanguage(translated, java.util.Locale.forLanguageTag(targetLocale),output.offline||output.card||stay);
                    } else if (conversationInterpretMode) {
                        scheduleConversationIdle();
                    }
                });
            } catch (Exception error) {
                String reason = error.getMessage() == null ?
                        error.getClass().getSimpleName() : error.getMessage();
                main.post(() -> {
                    if (!disposed && session == interpretationSession && attempt==translationAttempt) {
                        translationResult.setText("번역 실패: " + reason);
                        if(partner)sourceHint(Travel.error(error));
                        else if (interpretationTargetView != null)
                            interpretationTargetView.setText(Travel.error(error));
                        if(conversationInterpretMode)stopConversationMode();
                    }
                });
            } finally {
                main.post(() -> {
                    if (disposed || session != interpretationSession || attempt!=translationAttempt) return;
                    translationInProgress = false;
                    renderInterpreterStatus();
                    if (translationButton != null) translationButton.setEnabled(true);
                    if (conversationInterpretMode && (lastKoreanTranslation.isEmpty() || interpretationMuted
                            || speechOutput == null || !speechOutput.isReady())) {
                        if(featureScreen==1)stopConversationMode();
                        else {scheduleConversationIdle();listenAgain(1100L);}
                    }
                });
            }
        }, "m98-translation").start();
    }

    private void askGemini(String question) { askGemini(question,""); }
    private void askGemini(String question,String draft) {
        if (question == null || question.trim().isEmpty()) return;
        String local = OfflineQuickAnswer.answer(question, lastGlassesBattery);
        if (local != null) {
            if (conversationView != null) conversationView.setText("나: " + question + "\n안경: " + local);
            lastQuestion = question;
            lastAnswer = local;
            updateAiCards(question, local);
            RecentActivityStore.record(this, 0);
            if (speechOutput != null) speechOutput.speak(local);
            log("인터넷 없이 로컬 기능으로 답변");
            return;
        }
        if (aiRequestInProgress) { log("이전 질문을 처리 중입니다."); return; }
        final LocalQuery localQuery=LocalQuery.parse(question);
        if (localQuery==null && (gemini == null || !gemini.hasKey())) {
            log("Gemini API 키가 없어서 클라우드 전송을 하지 않았습니다.");
            if (conversationView != null) conversationView.setText("인식됨: " + question);
            updateAiCards(question, "설정에서 Gemini 키를 확인해 줘.");
            return;
        }
        aiRequestInProgress = true;
        if (talkButton != null) talkButton.setText("■  답변 요청 중지");
        setControlsEnabled(isConnected);
        final int requestGeneration = dialogueGeneration;
        if (askButton != null) askButton.setEnabled(false);
        conversationView.setText("질문: " + question + "\nGemini 답변 요청 중...");
        updateAiCards(question, "답변 준비 중…");
        log(localQuery==null?"Gemini 질문 전송":"위치 질문 확인");
        new Thread(() -> {
            try {
                String answer = localQuery==null?gemini.answerOrAsk(question,draft):LocationAnswers.answer(
                        getApplicationContext(),localQuery,()->requestGeneration==dialogueGeneration && !disposed,false);
                main.post(() -> {
                    if (disposed || requestGeneration != dialogueGeneration) {
                        log("새 음성 입력으로 이전 AI 응답 재생 취소");
                        return;
                    }
                    conversationView.setText("나: " + question + "\nAI: " + answer);
                    lastQuestion = question;
                    lastAnswer = answer;
                    updateAiCards(question, answer);
                    RecentActivityStore.record(this, 0);
                    log("Gemini 답변 수신 완료");
                    if (speechOutput != null) speechOutput.speak(answer);
                });
            } catch (Exception error) {
                String reason = error.getMessage() == null ?
                        error.getClass().getSimpleName() : error.getMessage();
                main.post(() -> {
                    if (disposed || requestGeneration != dialogueGeneration) return;
                    log("Gemini 요청 중단: " + reason);
                    conversationView.setText("질문: " + question + "\n연결 실패: " + reason);
                    updateAiCards(question, "연결에 실패했어. 잠시 후 다시 질문해 줘.");
                });
            } finally {
                main.post(() -> {
                    if (requestGeneration != dialogueGeneration || disposed) return;
                    aiRequestInProgress = false;
                    resetTalkButton();
                    if (askButton != null) askButton.setEnabled(true);
                });
            }
        }, "m98-gemini-request").start();
    }

        private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31 ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(requestCode, permissions, grants);
        if(requestCode==111 && pendingInterpretPermission){
            pendingInterpretPermission=false;
            final int requestedSession=interpretationSession;
            if(grants.length>0 && grants[0]==PackageManager.PERMISSION_GRANTED)main.post(()->{
                if(!disposed && appForeground && controlsVisible && requestedSession==interpretationSession
                        && !editingPane)startConversationMode(false);
            });
            else if(interpretationSourceView!=null){
                stopConversationMode();
                Toast.makeText(this,"마이크 권한이 필요해요.",Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (requestCode == PHOTO_PERMISSION) {
            if (!requestingPhotoPermission || disposed || !photoBusy) return;
            requestingPhotoPermission = false;
            if (grants.length > 0 && hasMediaPermission()) requestWifiPhotoImport();
            else failPhoto(Build.VERSION.SDK_INT >= 33 ? "주변 기기 권한이 필요해." : "정확한 위치 권한이 필요해.");
            return;
        }
        if (requestCode == 110) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) listBondedDevices();
            else log("Bluetooth 연결 권한이 필요합니다.");
        }
    }

    private void listBondedDevices() {
        if (!hasBluetoothPermission()) {
            log("블루투스 연결 권한이 없습니다.");
            return;
        }
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            log("휴대폰 블루투스를 먼저 켜 주세요.");
            return;
        }
        pairedDevices.clear();
        ArrayList<String> names = new ArrayList<>();
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        for (BluetoothDevice device : bonded) {
            String name = device.getName();
            if (name != null && (name.toUpperCase().contains("M98") ||
                    name.toUpperCase().contains("EYEVUE"))) {
                pairedDevices.add(device);
                names.add(name + " (등록됨)");
            }
        }
        // The tested device is named M98-2249. Never auto-connect to an unknown device.
        if (pairedDevices.isEmpty()) names.add("M98 기기가 없습니다. Bluetooth 설정에서 페어링 확인");
        ArrayAdapter<String> items = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, names);
        deviceSelector.setAdapter(items);
        log("발견된 M98/EYEVUE 페어링 장치: " + pairedDevices.size());
    }

    private void connectSelected() {
        if (!hasBluetoothPermission()) return;
        int selected = deviceSelector.getSelectedItemPosition();
        if (selected < 0 || selected >= pairedDevices.size()) {
            log("페어링된 M98 안경을 선택해 주세요.");
            return;
        }
        disconnect();
        userRequestedDisconnect = false;
        reconnectAttempts = 0;
        BluetoothDevice device = pairedDevices.get(selected);
        lastSelectedDevice = device;
        log("BLE 연결 시도: " + device.getName());
        status("연결 중...");
        try {
            gatt = device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) {
                log("connectGatt 실패");
                scheduleReconnect();
            } else {
                scheduleConnectionTimeout(gatt);
            }
        } catch (SecurityException e) {
            log("권한 오류: " + e.getMessage());
        }
    }

    private void scheduleConnectionTimeout(BluetoothGatt expected) {
        final int generation = ++connectionAttemptGeneration;
        main.postDelayed(() -> {
            if (disposed || generation != connectionAttemptGeneration ||
                    gatt != expected || isConnected || userRequestedDisconnect) return;
            log("BLE 연결 제한시간 15초 초과");
            disconnectInternal(false);
            scheduleReconnect();
        }, 15000L);
    }

    private void scheduleReconnect() {
        if (disposed || !appForeground || userRequestedDisconnect || lastSelectedDevice == null ||
                reconnectToggle == null || !reconnectToggle.isChecked()) return;
        final int generation = ++reconnectGeneration;
        reconnectAttempts = Math.min(8,reconnectAttempts+1);
        final boolean passive = reconnectAttempts > GlassesReconnect.QUICK_TRIES;
        final long delay = passive && reconnectAttempts==GlassesReconnect.QUICK_TRIES+1 ?
                0 : GlassesReconnect.retryMs(reconnectAttempts);
        status(GlassesReconnect.WAITING);
        main.postDelayed(() -> {
            if (disposed || !appForeground || generation != reconnectGeneration ||
                    userRequestedDisconnect || !reconnectToggle.isChecked() ||
                    gatt != null || !hasBluetoothPermission()) return;
            try {
                BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
                if (adapter == null || !adapter.isEnabled()) {
                    scheduleReconnect();
                    status(GlassesReconnect.RADIO_OFF);
                    return;
                }
                waitingForRange = passive;
                status(passive ? "안경이 가까워지면 다시 연결해요" : "안경 재연결 중");
                gatt = lastSelectedDevice.connectGatt(this, passive, callback, BluetoothDevice.TRANSPORT_LE);
                if (gatt == null) scheduleReconnect();
                else if (!passive) scheduleConnectionTimeout(gatt);
            } catch (SecurityException e) {
                status("블루투스 권한 확인");
            } catch (RuntimeException unavailable) {
                scheduleReconnect();
            }
        }, delay);
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt target, int status, int newState) {
            main.post(() -> {
                if (disposed || target != gatt) return;
                if (status == BluetoothGatt.GATT_SUCCESS &&
                        newState == BluetoothProfile.STATE_CONNECTED) {
                    isConnected = true;
                    waitingForRange = false;
                    connectionAttemptGeneration++;
                    reconnectGeneration++;
                    reconnectAttempts = 0;
                    status("BLE 연결됨 · 서비스 탐색 중");
                    negotiatedMtu = 23;
                    pendingMtu = target;
                    try {
                        if (hasBluetoothPermission() && target.requestMtu(517)) {
                            main.postDelayed(() -> discoverAfterMtu(target), 1800L);
                        } else discoverAfterMtu(target);
                    } catch (RuntimeException ignored) { discoverAfterMtu(target); }
                } else {
                    log("연결 종료: GATT status=" + status + ", state=" + newState);
                    status("연결되지 않음");
        getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE).edit()
                .putString(GlassesBackgroundService.KEY_STATUS, "대기").apply();
                    // Unexpected disconnect: clean the old GATT without marking it user initiated.
                    boolean shouldRetry = !userRequestedDisconnect;
                    disconnectInternal(false);
                    if (shouldRetry) scheduleReconnect();
                }
            });
        }

        @Override public void onMtuChanged(BluetoothGatt target, int mtu, int status) {
            main.post(() -> {
                if (disposed || target != gatt) return;
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu;
                log("BLE MTU " + negotiatedMtu);
                discoverAfterMtu(target);
            });
        }

        @Override public void onServicesDiscovered(BluetoothGatt target, int status) {
            main.post(() -> {
                if (disposed || target != gatt) return;
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    log("서비스 탐색 실패: " + status);
                    return;
                }
                BluetoothGattService service = target.getService(CONTROL_SERVICE);
                if (service == null) {
                    log("AA12 서비스가 없습니다. 다른 기기/펌웨어 가능성");
                    return;
                }
                writeCharacteristic = service.getCharacteristic(WRITE_CHAR);
                if (writeCharacteristic == null) {
                    log("AA13 쓰기 특성이 없습니다.");
                    return;
                }
                setControlsEnabled(true);
                log("AA12/AA13 준비 완료");
                queueNotify(target, service.getCharacteristic(AUDIO_NOTIFY), "AA14");
                queueNotify(target, service.getCharacteristic(PHOTO_NOTIFY), "AA15");
                BluetoothGattCharacteristic battery = DevicePower.characteristic(target);
                if (battery != null && (battery.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        && battery.getDescriptor(CCCD) != null)
                    queueNotify(target, battery, "배터리");
                enableNextNotification();
                status("안경 제어 준비됨");
                getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE).edit()
                        .putString(GlassesBackgroundService.KEY_STATUS, "연결됨").apply();
                if (lastSelectedDevice != null && hasBluetoothPermission()) {
                    getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE).edit()
                            .putString(GlassesBackgroundService.KEY_MAC,
                                    lastSelectedDevice.getAddress()).apply();
                }
            });
        }

        @Override public void onDescriptorWrite(BluetoothGatt target, BluetoothGattDescriptor desc, int status) {
            main.post(() -> {
                if (disposed || target != gatt) return;
                if(PHOTO_NOTIFY.equals(desc.getCharacteristic().getUuid()))
                    photoSubscribed=status==BluetoothGatt.GATT_SUCCESS;
                if(AUDIO_NOTIFY.equals(desc.getCharacteristic().getUuid()))
                    glassesSubscribed=status==BluetoothGatt.GATT_SUCCESS;
                log("알림 구독 " + (status == BluetoothGatt.GATT_SUCCESS ? "성공" : "실패: " + status));
                enableNextNotification();
            });
        }

        @Override public void onCharacteristicRead(BluetoothGatt target,
                BluetoothGattCharacteristic c, byte[] value, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS && DevicePower.LEVEL.equals(c.getUuid()))
                acceptBattery(target, PowerReadings.standard(value));
        }

        @Override @SuppressWarnings("deprecation")
        public void onCharacteristicRead(BluetoothGatt target, BluetoothGattCharacteristic c, int status) {
            if (Build.VERSION.SDK_INT < 33) onCharacteristicRead(target, c, c.getValue(), status);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt target,
                BluetoothGattCharacteristic characteristic, byte[] value) {
            if (target == gatt && !disposed) processPacket(target, characteristic.getUuid(), value);
        }

        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt target,
                BluetoothGattCharacteristic characteristic) {
            if (target == gatt && !disposed) processPacket(target, characteristic.getUuid(), characteristic.getValue());
        }

        @Override public void onCharacteristicWrite(BluetoothGatt target,
                BluetoothGattCharacteristic characteristic, int status) {
            main.post(() -> {
                if (target != gatt || disposed) return;
                if (status != BluetoothGatt.GATT_SUCCESS) log("쓰기 실패: " + status);
                else log("명령 전송 완료");
            });
        }
    };

    private void queueNotify(BluetoothGatt target,
            BluetoothGattCharacteristic characteristic, String label) {
        if (characteristic == null) {
            log(label + " 없음");
            return;
        }
        if (!hasBluetoothPermission()) return;
        try {
            if (!target.setCharacteristicNotification(characteristic, true)) {
                log(label + " 로컬 알림 등록 실패");
                return;
            }
            BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD);
            if (descriptor != null) pendingNotifications.add(descriptor);
            else log(label + " CCCD 없음");
        } catch (SecurityException e) {
            log(label + " 권한 문제");
        }
    }

    @SuppressWarnings("deprecation")
    private void enableNextNotification() {
        if (gatt == null || !hasBluetoothPermission()) return;
        if (pendingNotifications.isEmpty()) {
            if (!photoSubscribed && photoRetries < 2) {
                final BluetoothGatt current=gatt;
                photoRetries++;
                main.postDelayed(()->{
                    if(disposed || gatt!=current || !hasBluetoothPermission())return;
                    BluetoothGattService svc=current.getService(CONTROL_SERVICE);
                    if(svc!=null)queueNotify(current,svc.getCharacteristic(PHOTO_NOTIFY),"AA15 재연결");
                    enableNextNotification();
                },180L*photoRetries);
                return;
            }
            if(previewButton!=null)previewButton.setEnabled(photoSubscribed && isConnected && !loadingPickedPhoto && !photoBusy && !visionInProgress);
            DevicePower.readAfterSubscriptions(gatt);
            return;
        }
        BluetoothGattDescriptor desc = pendingNotifications.removeFirst();
        try {
            boolean started;
            if (Build.VERSION.SDK_INT >= 33) {
                started = gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        == BluetoothGatt.GATT_SUCCESS;
            } else {
                desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                started = gatt.writeDescriptor(desc);
            }
            if (!started) {
                log("알림 활성화 요청 실패");
                enableNextNotification();
            }
        } catch (SecurityException e) {
            log("알림 권한 오류");
        }
    }

    private void acceptBattery(BluetoothGatt target, int level) {
        if (!PowerReadings.valid(level)) return;
        main.post(() -> {
            if (disposed || target != gatt || !isConnected) return;
            lastGlassesBattery = level;
            DevicePower.record(this, target, level);
            status("안경 배터리 " + level + "%");
        });
    }

    private void processPacket(BluetoothGatt target, UUID source, byte[] bytes) {
        if (bytes == null) return;
        if (AUDIO_NOTIFY.equals(source) && bytes.length <= 15) {
            GlassesControls.Event event = GlassesControls.parse(bytes);
            if (event != GlassesControls.Event.NONE) {
                main.post(() -> {
                    if (target != gatt || disposed || !appForeground) return;
                    if (featureScreen == 4 || (voicePhotoPending &&
                            (event == GlassesControls.Event.CAPTURE_ACK || event == GlassesControls.Event.CAPTURE_DONE)))
                        onCameraEvent(event);
                    else if(featureScreen==1 && controlsVisible)onInterpreterKey(event);
                    else if (canUseDialogue()) onVoiceEvent(event);
                });
            }
        }
        if (DevicePower.LEVEL.equals(source)) {
            acceptBattery(target, PowerReadings.standard(bytes));
            return;
        }
        if (AUDIO_NOTIFY.equals(source) && bytes.length >= 5 && bytes[4] == 0x53) {
            acceptBattery(target, PowerReadings.m98(bytes));
            return;
        }
        // Throttle high-frequency audio logs; keep packet counts only.
        if (source.equals(AUDIO_NOTIFY) && bytes.length > 6 &&
                (bytes[4] & 0xff) == 0x46) {
            audioPackets++;
            // Validate and retain a bounded, short-lived copy for subsequent decoding work.
            // No persistent file writes or audio uploads.
            if (opusFrames.offer(bytes) && opusFrames.acceptedCount()==1) {
                long first=android.os.SystemClock.elapsedRealtime();
                main.post(() -> {
                    if(target==gatt && !disposed && micActive && oneButtonTalkActive &&
                            first>=dialogueMicStartedAt){
                        captureStart.packet(first);
                        if(partnerTurn)mintTarget.setText(direction.targetName()+" · 안경으로 듣는 중");
                    }
                });
            }
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - lastAudioUi > 1250) {
                lastAudioUi = now;
                main.post(() -> status("오디오 " + audioPackets + "패킷 · Opus 검증 "
                        + opusFrames.acceptedCount() + " · RAM " + opusFrames.queueSize()
                        + "프레임 · 거부 " + opusFrames.rejectedCount() + "\n진단: " + opusFrames.firstRejection()));
            }
            return;
        }
        if (source.equals(AUDIO_NOTIFY) && bytes.length >= 7 &&
                (bytes[0] & 255) == 0xAC && (bytes[1] & 255) == 0x55 &&
                (bytes[4] & 255) == 0x25) {
            final String network = OriginalPhoto.mediaSsid(bytes);
            final int session = photoGeneration;
            main.post(() -> {
                if (disposed || target != gatt || !transfer.current(session) || !mediaRequested) return;
                transfer.announced(session, network);
                connectMediaWhenReady(session);
            });
            return;
        }
        if (source.equals(PHOTO_NOTIFY) && bytes.length > 4 &&
                (bytes[0] & 255) == 0x52 && (bytes[1] & 255) == 0x58) {
            // Process the shutter event, assembler reset and frames in arrival order.
            byte[] frame=bytes.clone();
            long received=android.os.SystemClock.elapsedRealtime();
            main.post(()->{
                if(disposed || target!=gatt || !appForeground || !photoBusy || !afterShutter)return;
                int session=photoGeneration;
                if(!transfer.current(session))return;
                photoPackets++;
                BleJpegAssembler.Result image=photoAssembler.accept(frame);
                transfer.chunk(session,received,image!=null);
                if(image!=null)onBlePhoto(image,session);
            });
            return;
        }
        // For safety, UI shows only a short prefix of non-audio metadata.
        String preview = hex(bytes, Math.min(bytes.length, 28));
        main.post(() -> {
            log((source.equals(AUDIO_NOTIFY) ? "AA14" : "AA15") +
                    ": " + preview);
        });
    }

    private static String hex(byte[] data, int length) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < length; i++) {
            if (i > 0) out.append(' ');
            out.append(String.format(java.util.Locale.US, "%02X", data[i] & 0xff));
        }
        if (data.length > length) out.append(" ...");
        return out.toString();
    }

    @SuppressWarnings("deprecation")
    private boolean sendCommand(byte[] payload, String label) {
        if (gatt == null || writeCharacteristic == null || !isConnected || !hasBluetoothPermission()) {
            log("먼저 안경 BLE 연결을 완료해 주세요.");
            return false;
        }
        byte[] packet = new byte[5 + payload.length];
        packet[0] = (byte) 0xAB;
        packet[1] = 0x55;
        packet[2] = 0;
        packet[3] = (byte)(payload.length + 1);
        int checksum = 0;
        for (byte b : payload) checksum = (checksum + (b & 0xff)) & 0xff;
        System.arraycopy(payload, 0, packet, 4, payload.length);
        packet[packet.length - 1] = (byte)checksum;

        // Verified payload format: AB 55 [16-bit length] [command+args] [checksum].
        log(label + " → " + hex(packet, packet.length));
        try {
            boolean ok;
            if (Build.VERSION.SDK_INT >= 33) {
                ok = gatt.writeCharacteristic(writeCharacteristic, packet,
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS;
            } else {
                writeCharacteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                writeCharacteristic.setValue(packet);
                ok = gatt.writeCharacteristic(writeCharacteristic);
            }
            if (!ok) log("전송 시작 실패. 잠시 후 재시도해 주세요.");
            return ok;
        } catch (SecurityException e) {
            log("전송 권한 오류");
            return false;
        }
    }

    private static final int PHOTO_PERMISSION = 1172;
    private BluetoothGatt pendingMtu;
    private int negotiatedMtu;
    private boolean photoBusy, afterShutter, waitingForShot, mediaRequested;
    private boolean requestingPhotoPermission;
    private boolean previewOnly;
    private volatile int photoGeneration;

    private void discoverAfterMtu(BluetoothGatt device) {
        if (disposed || device != gatt || pendingMtu != device) return;
        pendingMtu = null;
        try {
            if (hasBluetoothPermission() && device.discoverServices()) return;
        } catch (SecurityException ignored) { }
        disconnectInternal(false);
        scheduleReconnect();
    }

    private void setPhotoBusy(boolean busy) {
        photoBusy = busy;
        busy = busy || loadingPickedPhoto;
        if (busy) photoStatus.setTextColor(Mint.HINT);
        photoPickerButton.setEnabled(!busy && !visionInProgress);
        photoWifiButton.setEnabled(!busy && !visionInProgress);
        if (fastPhotoToggle != null) fastPhotoToggle.setEnabled(!busy && !visionInProgress);
        if(previewButton!=null)previewButton.setEnabled(photoSubscribed && isConnected && !busy && !visionInProgress);
        photoButton.setEnabled(!busy && !visionInProgress && isConnected && writeCharacteristic != null);
        photoAnalyzeButton.setEnabled(!busy && !previewOnly && selectedJpeg != null && !visionInProgress);
    }

    private void beginPhoto(boolean capture) { beginPhoto(capture, false); }

    private void beginPhoto(boolean capture, boolean fromGlasses) { beginPhoto(capture,fromGlasses,false); }

    private void beginPhoto(boolean capture, boolean fromGlasses, boolean quick) {
        if (loadingPickedPhoto || photoBusy || visionInProgress || disposed || !appForeground) return;
        if (photoSpeaking && speechOutput!=null) { speechOutput.stop(); photoAudio(false); }
        long tappedAt = android.os.SystemClock.elapsedRealtime();
        if (!isConnected || writeCharacteristic == null || !hasBluetoothPermission()) {
            photoStatus.setText("먼저 안경을 연결해 줘.");
            return;
        }
        if (quick && !photoSubscribed) {
            String error = "사진 채널이 연결되지 않았어. 안경을 다시 연결해 줘.";
            photoStatus.setText(error);
            if(voicePhotoPending && speechOutput!=null)speechOutput.speak(error);
            return;
        }
        quickPhoto = quick;
        wifiImportRequestedAt = tappedAt;
        boolean fast = capture && (voicePhotoPending || (fastPhotoToggle != null && fastPhotoToggle.isChecked()));
        boolean reuse = !quick && !fromGlasses && fast && linkHeld && wifiImportRequestedAt < heldUntil &&
                wifiImporter.canReuse() && hasMediaPermission();
        if (reuse) {
            main.removeCallbacks(releaseHeld);
            linkHeld = false;
            mediaRequested = true;
        } else releaseHeldLink();
        shot = new FastCapture(fast, reuse, wifiImportRequestedAt);
        if (fromGlasses || voicePhotoPending || (capture && featureScreen == 4 &&
                PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true))) shot.requireWritten();
        externalShutter = fromGlasses || quick; // BLE-only, no automatic Wi-Fi
        final int session = ++photoGeneration;
        transfer.start(session, externalShutter?null:pairedPhotoNetwork(), !capture);
        afterShutter = capture;
        if (capture) retryCapture = false;
        setPhotoBusy(true);
        long wait = reuse || fromGlasses ? 0L : transfer.waitForRelease(wifiImportRequestedAt);
        if (wait > 0L) {
            // Drop packets left over from a preceding exposure during the quiet period.
            afterShutter = false;
            photoStatus.setText("이전 연결 정리 중… 곧 시작해.");
            main.postDelayed(() -> startPhotoOperation(session, capture), wait);
        } else startPhotoOperation(session, capture);
    }

    private String pairedPhotoNetwork() {
        if (gatt == null || !hasBluetoothPermission()) return "";
        try {
            return PocketPhotos.trusted(this, gatt.getDevice().getAddress());
        } catch (SecurityException denied) { return ""; }
    }

    private void startPhotoOperation(int session, boolean capture) {
        if (disposed || !transfer.current(session) || !photoBusy) return;
        if (!appForeground || !isConnected || writeCharacteristic == null) {
            failPhoto("안경 연결을 확인해 줘.");
            return;
        }
        afterShutter = capture;
        if (!capture) {
            requestWifiPhotoImport();
            return;
        }
        photoAssembler.reset();
        photoPackets = 0;
        selectedJpeg = null;
        previewOnly = false;
        photoAnalyzeButton.setEnabled(false);
        photoPreview.setImageDrawable(null);
        photoPreview.setVisibility(View.GONE);
        photoStatus.setTextColor(Mint.HINT);
        photoStatus.setText("안경으로 촬영 중…");
        photoAnswerView.setText("사진을 기다리는 중…");
        waitingForShot = true;
        long when = android.os.SystemClock.elapsedRealtime();
        transfer.shutter(session, when);
        shot.shutter(when);
        if(externalShutter){
            if (quickPhoto && !sendCommand(new byte[]{0x22,0x31},"블루투스 사진 촬영")) {
                failPhoto("안경에 촬영 요청을 보내지 못했어.");
                return;
            }
            photoStatus.setText("블루투스 미리보기 받는 중…");
            main.postDelayed(()->{
                if(transfer.current(session) && waitingForShot && externalShutter)
                    failPhoto(photoPackets>0?PocketShot.PARTIAL:PocketShot.NO_PREVIEW);
            },PocketShot.CAPTURE_LIMIT_MS);
            return;
        }
        if (!sendCommand(new byte[]{0x22, 0x31}, "사진 촬영")) {
            failPhoto("안경에 촬영 요청을 보내지 못했어. 다시 눌러 줘.");
            return;
        }
        retryCapture = true;
        photoWifiButton.setText(GET_ORIGINAL);
        if (shot.reuse) {
            waitingForShot = false;
            if (!wifiImporter.reuse(lastImportedPhoto, shot))
                failPhoto("이전 연결이 끊겼어. 원본 다시 받기를 눌러 줘.");
        } else if (shot.needsCompletion()) {
            main.postDelayed(() -> {
                if (transfer.current(session) && waitingForShot && shot != null && shot.waitingForCompletion())
                    failPhoto("촬영 완료 신호 없음");
            }, PocketShot.CAPTURE_LIMIT_MS);
        } else openMediaAfterPreview(session);
    }

    private void onCameraEvent(GlassesControls.Event event) {
        if ((featureScreen != 4 && !voicePhotoPending) || !isConnected || !appForeground || disposed) return;
        if (event == GlassesControls.Event.SHUTTER_KEY) {
            if (!controlsVisible) return;
            // The camera already fired. Only receive this capture.
            if (!photoBusy && !visionInProgress) beginPhoto(true, true);
            return;
        }
        if (!photoBusy || !afterShutter || shot == null || externalShutter) return;
        if (event == GlassesControls.Event.CAPTURE_DONE) captureWritten(photoGeneration);
        if (event == GlassesControls.Event.CAPTURE_ACK && shot.acknowledge()
                && waitingForShot && hasMediaPermission()) {
            final int session = photoGeneration;
            transfer.accelerate(session);
            if (shot.needsCompletion()) return;
            main.postDelayed(() -> {
                if (waitingForShot && transfer.current(session)) requestWifiPhotoImport();
            }, 120L);
        }
    }

    private void captureWritten(int session) {
        if (disposed || !transfer.current(session) || !photoBusy || !afterShutter || shot == null || externalShutter) return;
        // Mark the file ready even when a previously opened connection is in use.
        boolean first = shot.written();
        if (!first || !shot.needsCompletion() || !waitingForShot) return;
        main.postDelayed(() -> {
            if (waitingForShot && transfer.current(session)) requestWifiPhotoImport();
        },FastCapture.AFTER_CAPTURE_MS);
    }

    private void openMediaAfterPreview(int session) {
        if (!waitingForShot || disposed || !transfer.current(session) || shot == null || shot.needsCompletion()) return;
        long wait = transfer.waitForPreview(session, android.os.SystemClock.elapsedRealtime());
        if (wait > 0) main.postDelayed(() -> openMediaAfterPreview(session), wait);
        else if (wait == 0) requestWifiPhotoImport();
    }

    private boolean hasMediaPermission() {
        String name = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.NEARBY_WIFI_DEVICES
                : Manifest.permission.ACCESS_FINE_LOCATION;
        return checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestWifiPhotoImport() {
        if (externalShutter || !photoBusy || disposed || mediaRequested || requestingPhotoPermission) return;
        waitingForShot = false;
        if (!isConnected || writeCharacteristic == null || !appForeground) {
            failPhoto("안경을 연결한 뒤 원본을 가져와 줘.");
            return;
        }
        if (Build.VERSION.SDK_INT < 29) {
            failPhoto("Wi-Fi 원본은 Android 10 이상에서 받을 수 있어.");
            return;
        }
        if (!hasMediaPermission()) {
            requestingPhotoPermission = true;
            photoStatus.setText(Build.VERSION.SDK_INT >= 33 ?
                    "안경 연결을 위해 주변 기기 권한이 필요해." : "Wi-Fi 연결을 위해 위치 권한이 필요해.");
            String[] permissions = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.NEARBY_WIFI_DEVICES}
                    : new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION};
            requestPermissions(permissions, PHOTO_PERMISSION);
            return;
        }
        android.net.wifi.WifiManager wifi = (android.net.wifi.WifiManager)
                getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wifi == null || !wifi.isWifiEnabled()) {
            failPhoto("휴대폰 Wi-Fi를 켜고 다시 시도해 줘.");
            return;
        }
        openMediaLink(photoGeneration, false);
    }

    private void openMediaLink(int session, boolean secondTry) {
        if (disposed || !transfer.current(session) || mediaRequested || !photoBusy) return;
        if (!isConnected || !appForeground || writeCharacteristic == null) {
            failPhoto("안경 연결을 확인해 줘.");
            return;
        }
        photoStatus.setText("안경 Wi-Fi 준비 중…");
        if (selectedJpeg == null && featureScreen == 4)
            photoAnswerView.setText("안경에서 최근 원본을 가져올게.");
        mediaRequested = sendCommand(new byte[]{0x39, 0x30}, "원본 사진 Wi-Fi 열기");
        if (!mediaRequested) {
            // A local GATT write that was never queued may be retried once.
            if (!secondTry) main.postDelayed(() -> openMediaLink(session, true), 650L);
            else failPhoto("안경에 전송 요청을 보내지 못했어. [B1]");
            return;
        }
        transfer.mediaOpened(session, android.os.SystemClock.elapsedRealtime());
        connectMediaWhenReady(session);
    }

    private void connectMediaWhenReady(int session) {
        if (disposed || !appForeground || !photoBusy || !transfer.current(session)) return;
        long now = android.os.SystemClock.elapsedRealtime();
        long wait = transfer.waitForNetwork(session, now);
        if (wait > 0L) {
            main.postDelayed(() -> connectMediaWhenReady(session), wait);
        } else if (transfer.claim(session, now)) {
            String previous = voicePhotoPending || afterShutter
                    ? PocketPhotos.previous(this,transfer.networkName())
                    : retryCapture ? lastImportedPhoto : null;
            wifiImporter.begin(transfer.networkName(),previous,shot,featureScreen == 7);
        }
    }

    private void showPhoto(byte[] jpeg, Bitmap preview, boolean small) {
        glassesSelection = true; bluetoothSelection = false;
        selectedJpeg = jpeg;
        previewOnly = small;
        photoPreview.setImageBitmap(preview);
        photoPreview.setVisibility(View.VISIBLE);
        photoAnalyzeButton.setText("이 사진 설명해 줘");
        photoAnalyzeButton.setVisibility(View.VISIBLE);
        photoAnalyzeButton.setEnabled(!small && !photoBusy && !visionInProgress);
    }

    private void onBlePhoto(BleJpegAssembler.Result image, int session) {
        if (disposed || session != photoGeneration || !appForeground) return;
        boolean full = OriginalPhoto.fullSize(image.width, image.height);
        if (!photoBusy || !afterShutter) return;
        if(externalShutter){
            if(!waitingForShot || !transfer.current(session) ||
                    !PocketShot.validPreview(image.jpeg,image.width,image.height))return;
            boolean requested=quickPhoto;
            boolean spoken=voicePhotoPending;
            voicePhotoPending=false;
            voicePhotoQuestion=null;
            finishWifiTransferSafely(false);
            if(!spoken)showPhoto(image.jpeg,image.bitmap,false);
            else {glassesSelection=true;selectedJpeg=image.jpeg;previewOnly=false;}
            bluetoothSelection=true;
            photoStatus.setTextColor(Mint.GREEN);
            photoStatus.setText("블루투스 미리보기 · "+image.width+"×"+image.height);
            photoAnswerView.setText("미리보기가 도착했어요. 고화질 사진은 ‘Wi-Fi 원본 가져오기’를 눌러 주세요.");
            if(requested || PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true))
                describeSelectedPhoto(PocketShot.PROMPT);
            return;
        }
        if (shot != null && shot.waitingForCompletion()) {
            if (OriginalPhoto.complete(image.jpeg))
                main.postDelayed(() -> captureWritten(session),FastCapture.PREVIEW_GRACE_MS);
        } else if (shot != null) shot.written();
        if (voicePhotoPending) {
            if (waitingForShot) openMediaAfterPreview(session);
            return;
        }
        showPhoto(image.jpeg, image.bitmap, !full);
        photoAnswerView.setText((full ? "안경 사진 " : "미리보기 ") + image.width + "×" + image.height
                + " · Wi-Fi 원본을 확인하고 있어.");
        if (waitingForShot) openMediaAfterPreview(session);
    }

    private void handleWifiOriginal(byte[] jpeg, String remoteName) {
        if (disposed || !photoBusy) return;
        final int session = photoGeneration;
        final boolean archive = featureScreen == 7;
        final boolean spoken = voicePhotoPending;
        // A manual import or gallery selection never starts a cloud request.
        final boolean autoPhoto = featureScreen == 4 && afterShutter &&
                PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true);
        final boolean confirmedShot = (spoken || autoPhoto) && shot != null &&
                shot.confirmedCapture() && wifiImporter.uniqueSuccessor();
        photoStatus.setText("원본 사진 확인 중…");
        new Thread(() -> {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
                int width = opts.outWidth, height = opts.outHeight;
                if (!OriginalPhoto.fullSize(width, height))
                    throw new IllegalStateException("원본 사진 크기를 확인하지 못했어.");
                opts.inJustDecodeBounds = false;
                opts.inSampleSize = 1;
                while (Math.max(width, height) / opts.inSampleSize > 1280) opts.inSampleSize *= 2;
                Bitmap preview = spoken ? null : BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
                if (!spoken && preview == null) throw new IllegalStateException("사진을 열지 못했어.");
                if (session != photoGeneration) return;
                if (archive) photoLibrary.save(jpeg,false);
                final long savedAt = android.os.SystemClock.elapsedRealtime();
                main.post(() -> {
                    if (disposed || session != photoGeneration) return;
                    long elapsed = Math.max(0L, savedAt - wifiImportRequestedAt);
                    String timing = shot.timing(savedAt);
                    retryCapture = false;
                    lastImportedPhoto = remoteName;
                    if (featureScreen != 7 && gatt != null && hasBluetoothPermission()) {
                        try {
                            PocketPhotos.confirmed(this,gatt.getDevice().getAddress(),
                                    transfer.networkName() != null ? transfer.networkName() :
                                            wifiImporter.actualName(),remoteName);
                        } catch (SecurityException ignored) { }
                    }
                    finishWifiTransferSafely(true);
                    photoWifiButton.setText(featureScreen==7 ? "안경에서 사진 골라 받기" : GET_ORIGINAL);
                    if (spoken) {
                        String prompt = voicePhotoQuestion;
                        voicePhotoQuestion = null;
                        voicePhotoPending = false;
                        releaseHeldLink();
                        if (!confirmedShot) {
                            conversationView.setText("방금 찍은 사진인지 확인하지 못했어. 사진 설명에서 확인해 줘.");
                            resetTalkButton();
                            return;
                        }
                        glassesSelection = true; bluetoothSelection = false;
                        previewOnly = false;
                        selectedJpeg = jpeg;
                        describeSelectedPhoto(prompt);
                        return;
                    }
                    photoStatus.setTextColor(Mint.GREEN);
                    if (featureScreen == 4) {
                        showPhoto(jpeg, preview, false);
                        if (autoPhoto && confirmedShot && appForeground) {
                            describeSelectedPhoto(PocketShot.PROMPT);
                            return;
                        }
                        if (autoPhoto && !confirmedShot) {
                            photoStatus.setText("촬영 일치 미확인 · 3200×2400");
                            photoAnswerView.setText("방금 찍은 사진인지 확인하지 못했어. 사진이 맞으면 아래 버튼으로 설명을 들을 수 있어.");
                            return;
                        }
                        String setup = "";
                        if (PocketMode.enabled(this) && PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true))
                            setup = pairedPhotoNetwork().isEmpty() ?
                                    "\n안경 Wi-Fi 이름을 확인하지 못했어. 앞버튼 미리보기는 블루투스로 받아." :
                                    "\n주머니 모드에 안경 Wi-Fi 이름을 저장했어.";
                        photoAnswerView.setText(timing + setup + (linkHeld ?
                                "\n12초 안에 다시 찍으면 연결을 재사용해." :
                                "\n원하는 사진인지 확인하고 설명을 눌러 줘."));
                    } else refreshPhotoLibrary();
                    photoStatus.setText(String.format(java.util.Locale.KOREA,
                            (archive ? "원본 저장 완료" : "원본 수신 완료") + " · %d×%d · %.3f초", width, height, elapsed / 1000d));
                });
            } catch (Exception error) {
                main.post(() -> {
                    if (!disposed && session == photoGeneration)
                        failPhoto(error instanceof IllegalStateException ? error.getMessage() : "사진 저장에 실패했어.");
                });
            }
        }, "m98-photo-save").start();
    }

    private void failPhoto(String reason) {
        if (disposed || !photoBusy) return;
        boolean bluetooth=externalShutter;
        if (voicePhotoPending) {
            voicePhotoPending = false;
            voicePhotoQuestion = null;
            conversationView.setText(reason);
        }
        boolean search = reason != null && (reason.contains("[W1-P]") || reason.contains("[W1-S]"));
        if (search) transfer.searchFailed(photoGeneration);
        finishWifiTransferSafely(false);
        photoStatus.setTextColor(Color.rgb(255, 193, 115));
        photoStatus.setText(reason);
        if(bluetooth){
            String tip=PocketShot.PARTIAL.equals(reason) || PocketShot.NO_PREVIEW.equals(reason)
                    ? PocketShot.failureSpeech(reason,false)
                    : reason==null?"블루투스 사진을 받지 못했어.":reason;
            photoWifiButton.setText(GET_ORIGINAL);
            photoAnswerView.setText(tip+"\n사진 채널 "+(photoSubscribed?"연결됨":"등록 실패")+" · 사진 조각 "+photoPackets+"개");
            if(appForeground && isConnected && speechOutput!=null &&
                    PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true))speechOutput.speak(tip);
            return;
        }
        photoWifiButton.setText(featureScreen == 7 ? "안경에서 사진 골라 받기" : "원본 다시 받기");
        if (featureScreen == 4) {
            String current = selectedJpeg == null ? "" :
                    (previewOnly ? "미리보기는 도착했어. " : "현재 사진은 그대로 있어. ");
            photoAnswerView.setText(current + (search ?
                    "안경 Wi-Fi에 연결되지 않았어. 연결 창을 닫고 앱에서 ‘원본 다시 받기’를 눌러 줘. 다시 찍을 필요는 없어." :
                    "원본은 저장되지 않았어. ‘원본 다시 받기’를 누르면 최근 사진을 가져와."));
        }
        log("안경 원본: " + reason);
    }

    private void finishWifiTransferSafely(boolean received) {
        if (glassesChooser != null) { glassesChooser.dismiss(); glassesChooser = null; }
        boolean keep = received && featureScreen == 4 && appForeground && isConnected &&
                shot != null && shot.fast && mediaRequested && wifiImporter.canReuse();
        if (shot != null) shot.stop();
        shot = null;
        externalShutter=quickPhoto=false;
        transfer.finish(photoGeneration, android.os.SystemClock.elapsedRealtime(), received);
        ++photoGeneration;
        waitingForShot = false;
        requestingPhotoPermission = false;
        afterShutter = false;
        if (keep) {
            linkHeld = true;
            heldUntil = android.os.SystemClock.elapsedRealtime() + FastCapture.KEEP_LINK_MS;
            main.postDelayed(releaseHeld, FastCapture.KEEP_LINK_MS);
        } else endPhotoLink(mediaRequested);
        mediaRequested = false;
        setPhotoBusy(false);
    }

    private void releaseHeldLink() {
        if (!linkHeld) return;
        linkHeld = false;
        main.removeCallbacks(releaseHeld);
        endPhotoLink(true);
        if (!disposed && !photoBusy && photoAnswerView != null && featureScreen == 4) {
            String message = photoAnswerView.getText().toString();
            if (message.contains("12초 안에 다시 찍으면"))
                photoAnswerView.setText(message.substring(0, message.indexOf("12초 안에 다시 찍으면"))
                        + "원하는 사진인지 확인하고 설명을 눌러 줘.");
        }
    }

    private void endPhotoLink(boolean opened) {
        wifiImporter.cancel();
        if (!opened) return;
        transfer.released(android.os.SystemClock.elapsedRealtime());
        if (!disposed && isConnected && writeCharacteristic != null)
            sendCommand(new byte[]{0x44, 0x30, 0x01}, "원본 전송 종료 · 안경 사진 유지");
    }

    private void setControlsEnabled(boolean enabled) {
        updateDialogueKeys();
        if(featureScreen==0 && !sharedDialogue && mintPhase!=null)
            renderTalk(aiSpeechPlaying?PocketMode.SPEAKING:oneButtonTalkActive?PocketMode.HEARING:
                    voicePhotoPending?PocketMode.PHOTO:
                    closingQuestion||voiceCommandBusy||aiRequestInProgress||visionInProgress?
                            PocketMode.THINKING:PocketMode.IDLE,enabled && writeCharacteristic!=null);
        else if (talkButton != null && !sharedDialogue) {
            talkButton.setEnabled(oneButtonTalkActive || aiSpeechPlaying || closingQuestion ||
                    voiceCommandBusy || aiRequestInProgress ||
                    (enabled && writeCharacteristic != null && !playbackInProgress));
        }
        if (startButton != null) startButton.setEnabled(enabled);
        if (stopButton != null) stopButton.setEnabled(enabled);
        if(previewButton!=null)previewButton.setEnabled(enabled && photoSubscribed && !loadingPickedPhoto && !photoBusy && !visionInProgress);
        if (photoButton != null)
            photoButton.setEnabled(enabled && writeCharacteristic != null && !loadingPickedPhoto && !photoBusy && !visionInProgress);
        if (playButton != null) playButton.setEnabled(enabled && !micActive && !playbackInProgress
                && opusFrames.queueSize() > 0);
        if (recognizeButton != null) recognizeButton.setEnabled(
                enabled && !micActive && !playbackInProgress && opusFrames.queueSize() > 0
                && (transcriber == null || !transcriber.isBusy()));
        if (systemRecognizeButton != null) systemRecognizeButton.setEnabled(
                enabled && !micActive && !playbackInProgress && opusFrames.queueSize() > 0
                && (transcriber == null || !transcriber.isBusy()));
    }

    private void disconnect() {
        disconnectInternal(true);
    }

    private void disconnectInternal(boolean userInitiated) {
        photoRetries=0;
        photoSubscribed=glassesSubscribed=false;
        if(partnerTurn)stopConversationMode();
        releaseHeldLink();
        watchCommand.clear();
        if (featureScreen == 0 && !disposed) stopDialogue();
        mediaKeys.close();
        pendingMtu = null;
        voicePhotoPending = false;
        voicePhotoQuestion = null;
        if (photoBusy) failPhoto("안경 연결이 끊겼어. 다시 연결한 뒤 원본을 가져와 줘.");
        transfer.disconnect();
        lastImportedPhoto = null;
        ++photoGeneration;
        stopConversationMode();
        if (userInitiated) {
            getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE)
                    .edit().remove(GlassesBackgroundService.KEY_MAC)
                    .putBoolean(PocketMode.ENABLED,false).remove(PocketMode.DEVICE).apply();
            stopService(new Intent(this, GlassesBackgroundService.class));
            userRequestedDisconnect = true;
            reconnectGeneration++;
            reconnectAttempts = 0;
        }
        BluetoothGatt old = gatt;
        waitingForRange = false;
        connectionAttemptGeneration++;
        gatt = null;
        isConnected = false;
        writeCharacteristic = null;
        pendingNotifications.clear();
        opusFrames.clear();
        lastGlassesBattery = -1;
        // Retain the *last measured* battery reading with its timestamp.
        // The home screen labels stale readings as historic, never live.
        photoAssembler.reset();
        micActive = false;
        micSessionGeneration++;
        userStoppedMic = true;
        oneButtonTalkActive = false;
        aiSpeechPlaying = false;
        shortInputWindow = false;
        if (talkButton != null) talkButton.setText("🎙  AI 대화 시작");
        setControlsEnabled(false);
        if (old != null) {
            try {
                if (hasBluetoothPermission()) old.disconnect();
            } catch (SecurityException ignored) { }
            old.close();
        }
        if (connectButton != null) connectButton.setText("안경 연결");
        status("연결되지 않음");
    }

    private void closeGatt(BluetoothGatt target) {
        if (target == gatt) disconnect();
        else target.close();
    }

    private void status(String msg) {
        statusView.setText(msg);
        if (connectButton != null) connectButton.setText(isConnected ? "안경 연결 해제" : "안경 연결");
    }

    private void log(String msg) {
        if (messages.length() > 18000) messages.delete(0, 9000);
        messages.append(msg).append('\n');
        logView.setText(messages.toString());
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override protected void onStart() {
        super.onStart();
        appForeground = true;
        if (sharedDialogue) {
            if (!PocketMode.enabled(this)) { finish(); return; }
            PocketMode.attach(pocketScreen);
            PocketMode.ensure(this);
            return;
        }
        // The watch form sends text over the Wear data layer. Reclaiming the glasses
        // link here would cancel the pocket session, including any in-flight speech.
        if (featureScreen == 3 && PocketMode.enabled(this)) {
            PocketMode.ensure(this);
            return;
        }
        stopService(new Intent(this, GlassesBackgroundService.class));
        // Reclaim the BLE connection for foreground dialogue and camera commands.
        if (gatt == null && hasBluetoothPermission()) {
            String address = getSharedPreferences(
                    GlassesBackgroundService.PREFS, MODE_PRIVATE).getString(
                    GlassesBackgroundService.KEY_MAC, "");
            if (address.matches("(?i)[a-f0-9]{2}(:[a-f0-9]{2}){5}")) {
                main.postDelayed(() -> {
                    if (disposed || !appForeground || gatt != null || !hasBluetoothPermission())
                        return;
                    BluetoothManager manager = (BluetoothManager)
                            getSystemService(BLUETOOTH_SERVICE);
                    BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
                    if (adapter == null || !address.equalsIgnoreCase(
                            getSharedPreferences(GlassesBackgroundService.PREFS,MODE_PRIVATE)
                            .getString(GlassesBackgroundService.KEY_MAC,""))) return;
                    try {
                        lastSelectedDevice = adapter.getRemoteDevice(address);
                        userRequestedDisconnect = false;
                        if (!adapter.isEnabled()) { scheduleReconnect(); return; }
                        gatt = lastSelectedDevice.connectGatt(this, false, callback,
                                BluetoothDevice.TRANSPORT_LE);
                        if (gatt != null) scheduleConnectionTimeout(gatt);
                        else scheduleReconnect();
                    } catch (IllegalArgumentException | SecurityException error) {
                        log("안경 자동 연결 실패 · 설정에서 다시 연결해 줘.");
                    }
                }, 700L);
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        controlsVisible = true;
        if (sharedDialogue) { PocketMode.render(); return; }
        if(featureScreen==1 && !conversationInterpretMode && targetLanguageSelector!=null){
            android.content.SharedPreferences p=PocketMode.prefs(this);
            changeDirection(screenPair(InterpretationDirection.restore(p.getString(PocketMode.WATCH_LANG,null),
                    p.getInt("interpret_source",-1),p.getInt("interpret_target",-1))));
        }
        if(featureScreen==1){
            observeConnection();
            setInterpretationButton(conversationInterpretMode);
            if(typed.action()==TypedTranslation.Action.WAIT){
                main.removeCallbacks(translateDraft);
                main.postDelayed(translateDraft,TypedTranslation.DELAY_MS);
            }
        }
        if(featureScreen==3 && outboundLanguageSelector!=null){
            String key=PocketMode.prefs(this).getString(PocketMode.WATCH_LANG,"ja");
            int position=java.util.Arrays.asList(WatchLanguages.CODES).indexOf(key);
            if(position>=0)outboundLanguageSelector.setSelection(position,false);
        }
        updateDialogueKeys();
    }

    @Override protected void onPause() {
        controlsVisible = false;
        mediaKeys.close();
        releaseHeldLink();
        if (sharedDialogue) { super.onPause(); return; }
        if(featureScreen==1){
            setPaneEditing(false);
            cancelDraft();
            stopObservingConnection();
            if(conversationInterpretMode)stopConversationMode();
        }else if(travelMic!=null)stopConversationMode();
        // Return ownership from settings, gallery or translation while still visible.
        if (PocketMode.enabled(this) && hasBluetoothPermission() && !photoBusy) {
            PocketMode.ensure(this);
            super.onPause();
            return;
        }
        // Keep the passive receiver for users who did not enable pocket controls.
        if (!photoBusy && isConnected && lastSelectedDevice != null && hasBluetoothPermission() &&
                getSharedPreferences(GlassesBackgroundService.PREFS, MODE_PRIVATE)
                        .getBoolean(GlassesBackgroundService.KEY_KEEP, true)) {
            Intent background = new Intent(this, GlassesBackgroundService.class);
            background.putExtra(GlassesBackgroundService.EXTRA_MAC,
                    lastSelectedDevice.getAddress());
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(background);
                else startService(background);
            } catch (RuntimeException error) {
                log("백그라운드 연결 시작 실패 · 설정을 확인해 줘.");
            }
        }
        super.onPause();
    }

    @Override protected void onStop() {
        if (sharedDialogue) {
            PocketMode.detach(pocketScreen);
            appForeground = false;
            super.onStop();
            return;
        }
        stopConversationMode();
        stopMicWhenLeavingScreen();
        // Handoff to connectedDevice foreground service; do not keep a second
        // competing GATT connection tied to a stopped Activity.
        if (photoBusy && PocketMode.enabled(this) && hasBluetoothPermission())
            PocketMode.ensure(this);
        if (gatt != null) disconnectInternal(false);
        appForeground = false;
        reconnectGeneration++;
        super.onStop();
    }

    @Override protected void onDestroy() {
        disposed = true;
        if(historyDialog!=null)historyDialog.dismiss();
        if (photoViewer != null) { photoViewer.dismiss(); photoViewer = null; }
        cancelDraft();
        draftWork.shutdownNow();
        if (sharedDialogue) {
            PocketMode.detach(pocketScreen);
            super.onDestroy();
            return;
        }
        mediaKeys.close();
        ++photoGeneration;
        transfer.disconnect();
        if (wifiImporter != null) wifiImporter.cancel();
        selectedJpeg = null;
        dialogueGeneration++;
        if (transcriber != null) transcriber.stop();
        releaseIncomingRecognizer();
        if (routeMonitor != null) routeMonitor.close();
        if (speechOutput != null) speechOutput.close();
        if (callTone != null) { callTone.release(); callTone = null; }
        // Do not clear the selected device or stop the background photo receiver.
        disconnectInternal(false);
        super.onDestroy();
    }
}
