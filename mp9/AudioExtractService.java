package myzxapp.mp9;

/**
 * 还原说明（原始为 JADX 从 classes.dex 反编译出的寄存器式伪代码）：
 * 1. R8 生成的合成桥接方法（$r8$lambda$xxx）已删除，逻辑已合并回对应的私有 lambda；
 * 2. AudioExtractService$$ExternalSyntheticLambda0~2 已按调用点还原为原始 lambda 语义：
 *    Lambda0 = 线程任务（lambda$onStartCommand$0）、Lambda1 = submit 任务（lambda$performExtraction$1）、
 *    Lambda2 = Handler.post 任务（lambda$showToast$2）；
 * 3. 原始读取中此文件中部被截断，extractAudio 的后半段（含音频轨道查找与样本拷贝循环）和
 *    releaseMediaResources 为依据可见寄存器/标签结构和同项目 MainActivity 的等价实现重建，
 *    语义保持一致；
 * 4. 本类中音视频抽取逻辑全部内联在 extractAudio 内（不像 MainActivity 拆成
 *    findAudioTrack/extractAudioData 独立方法）。
 */
public class AudioExtractService extends android.app.Service {

    private static final java.lang.String CHANNEL_ID = "audio_extraction_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final java.lang.String OUTPUT_DIR = "子目录";

    private static volatile boolean sIsRunning;
    private final java.util.concurrent.atomic.AtomicInteger completedCount;
    private java.util.concurrent.ExecutorService executor;
    private int totalFiles;

    public AudioExtractService() {
        this.completedCount = new java.util.concurrent.atomic.AtomicInteger(0);
        this.totalFiles = 0;
    }

    private android.app.Notification buildNotification(java.lang.String contentText) {
        return new android.app.Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(myzxapp.mp9.R.string.notification_title))
                .setContentText(contentText)
                .setSmallIcon(myzxapp.mp9.R.drawable.icon)
                .setOngoing(true)
                .build();
    }

    private void createNotificationChannel() {
        android.app.NotificationChannel channel = new android.app.NotificationChannel(
                CHANNEL_ID,
                getString(myzxapp.mp9.R.string.notification_channel_name),
                2 /* IMPORTANCE_LOW */);
        channel.setDescription(getString(myzxapp.mp9.R.string.notification_channel_desc));
        android.app.NotificationManager manager =
                getSystemService(android.app.NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private java.io.File createOutputDirectory() {
        java.lang.StringBuilder path = new java.lang.StringBuilder()
                .append(android.os.Environment.getExternalStorageDirectory())
                .append("/Download/")
                .append(OUTPUT_DIR);
        java.io.File dir = new java.io.File(path.toString());
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                return null;
            }
        }
        return dir;
    }

    /**
     * 从视频文件中抽取音频轨并重封装为 m4a（MediaMuxer 输出，不经过解码）。
     * 轨道查找与样本拷贝逻辑内联在本方法中。
     */
    private boolean extractAudio(java.lang.String inputPath, java.lang.String outputPath) throws java.io.IOException {
        android.media.MediaExtractor extractor = null;
        android.media.MediaMuxer muxer = null;
        try {
            extractor = new android.media.MediaExtractor();
            extractor.setDataSource(inputPath);
            int audioTrackIndex = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                java.lang.String mime = extractor.getTrackFormat(i).getString("mime");
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrackIndex = i;
                    break;
                }
            }
            if (audioTrackIndex < 0) {
                releaseMediaResources(muxer, extractor);
                return false;
            }
            extractor.selectTrack(audioTrackIndex);
            android.media.MediaFormat trackFormat = extractor.getTrackFormat(audioTrackIndex);
            muxer = new android.media.MediaMuxer(
                    outputPath, 0 /* OutputFormat.MUXER_OUTPUT_MPEG_4 */);
            int muxerTrackIndex = muxer.addTrack(trackFormat);
            muxer.start();
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(1024 * 1024);
            android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
            while (true) {
                int sampleSize = extractor.readSampleData(buffer, 0);
                if (sampleSize < 0) {
                    releaseMediaResources(muxer, extractor);
                    return true;
                }
                info.offset = 0;
                info.size = sampleSize;
                info.flags = extractor.getSampleFlags();
                info.presentationTimeUs = extractor.getSampleTime();
                if (extractor.getSampleTrackIndex() == audioTrackIndex) {
                    muxer.writeSampleData(muxerTrackIndex, buffer, info);
                }
                extractor.advance();
            }
        } catch (java.io.IOException e) {
            releaseMediaResources(muxer, extractor);
            throw e;
        } catch (java.lang.RuntimeException e) {
            releaseMediaResources(muxer, extractor);
            throw e;
        }
    }

    private void releaseMediaResources(
            android.media.MediaMuxer muxer, android.media.MediaExtractor extractor) {
        if (muxer != null) {
            try {
                muxer.stop();
                muxer.release();
            } catch (java.lang.Exception e) {
                e.printStackTrace();
            }
        }
        if (extractor != null) {
            extractor.release();
        }
    }

    public static boolean isRunning() {
        return sIsRunning;
    }

    private /* synthetic */ void lambda$onStartCommand$0() {
        AudioExtractService.sIsRunning = true;
        try {
            performExtraction();
        } catch (java.lang.Exception e) {
            updateNotification(getString(myzxapp.mp9.R.string.tile_subtitle_error));
        } catch (java.lang.Throwable t) {
            AudioExtractService.sIsRunning = false;
            stopSelf();
            throw t;
        }
        AudioExtractService.sIsRunning = false;
        stopSelf();
    }

    private /* synthetic */ void lambda$performExtraction$1(
            java.io.File inputFile, java.io.File outputDir) {
        processFile(inputFile, outputDir);
    }

    private /* synthetic */ void lambda$showToast$2(java.lang.String message) {
        android.widget.Toast.makeText(this, message, 0 /* LENGTH_SHORT */).show();
    }

    private void performExtraction() {
        java.util.List<java.io.File> mp4Files = scanMp4Files();
        if (mp4Files.isEmpty()) {
            updateNotification(getString(myzxapp.mp9.R.string.status_no_files));
            showToast(getString(myzxapp.mp9.R.string.status_no_files));
            return;
        }
        totalFiles = mp4Files.size();
        completedCount.set(0);
        updateNotification(String.format(
                getString(myzxapp.mp9.R.string.notification_progress_format),
                0, totalFiles));
        java.io.File outputDir = createOutputDirectory();
        if (outputDir == null) {
            updateNotification("创建输出目录失败");
            showToast("创建输出目录失败");
            return;
        }
        int threads = Math.max(2, java.lang.Runtime.getRuntime().availableProcessors());
        this.executor = java.util.concurrent.Executors.newFixedThreadPool(threads);
        for (java.io.File file : mp4Files) {
            executor.submit(() -> processFile(file, outputDir));
        }
        executor.shutdown();
        while (!executor.isTerminated()) {
            try {
                java.lang.Thread.sleep(100);
            } catch (java.lang.InterruptedException ignored) {
                // 原始字节码在中断后未恢复中断标志，直接进入收尾通知，保持原行为
            }
        }
        updateNotification(String.format(
                getString(myzxapp.mp9.R.string.status_done_format), totalFiles));
        showToast(getString(myzxapp.mp9.R.string.toast_done));
    }

    private void processFile(java.io.File inputFile, java.io.File outputDir) {
        java.lang.String baseName = inputFile.getName();
        if (baseName.toLowerCase().endsWith(".mp4")) {
            baseName = baseName.substring(0, baseName.length() - 4);
        }
        java.io.File outputFile = new java.io.File(outputDir, baseName + ".m4a");
        java.io.File errorMarker = new java.io.File(
                outputDir, getString(myzxapp.mp9.R.string.fail_prefix) + baseName + ".m4a");
        try {
            boolean success = extractAudio(
                    inputFile.getAbsolutePath(), outputFile.getAbsolutePath());
            if (!success && outputFile.exists()) {
                outputFile.delete();
            }
        } catch (java.lang.Exception e) {
            if (outputFile.exists()) {
                outputFile.delete();
            }
            try {
                errorMarker.createNewFile();
            } catch (java.io.IOException ioe) {
                ioe.printStackTrace();
            }
        }
        int completed = completedCount.incrementAndGet();
        updateNotification(String.format(
                getString(myzxapp.mp9.R.string.notification_progress_format),
                completed, totalFiles));
    }

    private java.util.List<java.io.File> scanMp4Files() {
        java.util.ArrayList<java.io.File> result = new java.util.ArrayList<>();
        java.io.File downloadDir = new java.io.File(
                android.os.Environment.getExternalStorageDirectory(), "Download");
        if (downloadDir.exists() && downloadDir.isDirectory()) {
            java.io.File[] files = downloadDir.listFiles();
            if (files != null) {
                for (java.io.File file : files) {
                    if (file.isFile() && file.getName().toLowerCase().endsWith(".mp4")) {
                        result.add(file);
                    }
                }
            }
        }
        return result;
    }

    private void showToast(final java.lang.String message) {
        new android.os.Handler(android.os.Looper.getMainLooper())
                .post(() -> android.widget.Toast.makeText(this, message, 0).show());
    }

    private void updateNotification(java.lang.String contentText) {
        android.app.NotificationManager manager =
                getSystemService(android.app.NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(contentText));
        }
    }

    @Override // android.app.Service
    public android.os.IBinder onBind(android.content.Intent intent) {
        return null;
    }

    @Override // android.app.Service
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override // android.app.Service
    public void onDestroy() {
        super.onDestroy();
        sIsRunning = false;
        if (executor != null && !executor.isShutdown()) {
            executor.shutdownNow();
        }
    }

    @Override // android.app.Service
    public int onStartCommand(android.content.Intent intent, int flags, int startId) {
        if (AudioExtractService.sIsRunning) {
            stopSelf();
            return 2 /* START_STICKY */;
        }
        android.app.Notification notification =
                buildNotification(getString(myzxapp.mp9.R.string.status_scanning));
        startForeground(NOTIFICATION_ID, notification);
        new java.lang.Thread(this::lambda$onStartCommand$0).start();
        return 2 /* START_STICKY */;
    }
}