package myzxapp.mp9;

/**
 * 还原说明（原始为 JADX 从 classes.dex 反编译出的寄存器式伪代码）：
 * 1. R8 生成的合成桥接方法（$r8$lambda$xxx）已删除，逻辑已合并回对应的私有 lambda；
 * 2. MainActivity$$ExternalSyntheticLambda0~6 已按调用点还原成原始 lambda/匿名类语义；
 * 3. Activity 的泛型参数（R.id、R.string 等）恢复正常 Java 写法。
 */
public class MainActivity extends android.app.Activity {

    private static final java.lang.String OUTPUT_DIR = "子目录";
    private static final int REQUEST_CODE_STORAGE = 100;

    private final java.util.concurrent.atomic.AtomicInteger completedCount;
    private android.widget.ProgressBar progressBar;
    private android.widget.TextView statusText;
    private int totalFiles;

    public MainActivity() {
        this.completedCount = new java.util.concurrent.atomic.AtomicInteger(0);
        this.totalFiles = 0;
    }

    private boolean checkStoragePermission() {
        return android.os.Environment.isExternalStorageManager();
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

    private void deleteFileIfExists(java.io.File file) {
        if (file.exists()) {
            file.delete();
        }
    }

    /**
     * 从视频文件中抽取音频轨并重封装为 m4a（MediaMuxer 输出，不经过解码）。
     */
    private boolean extractAudio(java.lang.String inputPath, java.lang.String outputPath) throws java.io.IOException {
        java.io.IOException failure = null;
        android.media.MediaExtractor extractor = null;
        android.media.MediaMuxer muxer = null;
        try {
            extractor = new android.media.MediaExtractor();
            extractor.setDataSource(inputPath);
            int audioTrackIndex = findAudioTrack(extractor);
            if (audioTrackIndex < 0) {
                return false;
            }
            extractor.selectTrack(audioTrackIndex);
            android.media.MediaFormat trackFormat = extractor.getTrackFormat(audioTrackIndex);
            muxer = new android.media.MediaMuxer(outputPath, 0 /* OutputFormat.MUXER_OUTPUT_MPEG_4 */);
            int muxerTrackIndex = muxer.addTrack(trackFormat);
            muxer.start();
            extractAudioData(extractor, audioTrackIndex, muxer, muxerTrackIndex);
            return true;
        } catch (java.io.IOException e) {
            failure = e;
        } catch (java.lang.Throwable t) {
            releaseMediaResources(muxer, extractor);
            throw t;
        }
        if (failure != null) {
            failure.printStackTrace();
        }
        releaseMediaResources(muxer, extractor);
        throw failure;
    }

    private void extractAudioData(android.media.MediaExtractor extractor, int audioTrackIndex,
                                  android.media.MediaMuxer muxer, int muxerTrackIndex) {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(1024 * 1024);
        android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
        while (true) {
            int sampleSize = extractor.readSampleData(buffer, 0);
            if (sampleSize < 0) {
                return;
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
    }

    private int findAudioTrack(android.media.MediaExtractor extractor) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            java.lang.String mime = extractor.getTrackFormat(i).getString("mime");
            if (mime != null && mime.startsWith("audio/")) {
                return i;
            }
        }
        return -1;
    }

    private java.lang.String getBaseFileName(java.lang.String fileName) {
        if (fileName.toLowerCase().endsWith(".mp4")) {
            return fileName.substring(0, fileName.length() - 4);
        }
        return fileName;
    }

    private void handleExtractionFailure(java.io.File outputFile, java.io.File errorMarker) {
        deleteFileIfExists(outputFile);
        try {
            errorMarker.createNewFile();
        } catch (java.io.IOException e) {
            e.printStackTrace();
        }
    }

    private void initViews() {
        progressBar = (android.widget.ProgressBar) findViewById(myzxapp.mp9.R.id.progress);
        statusText = (android.widget.TextView) findViewById(myzxapp.mp9.R.id.status);
    }

    private void loadCustomFont() {
        try {
            android.graphics.Typeface typeface =
                    android.graphics.Typeface.createFromAsset(getAssets(), "minecraft.ttf");
            statusText.setTypeface(typeface);
        } catch (java.lang.Exception e) {
            e.printStackTrace();
        }
    }

    private void processFile(java.io.File inputFile, java.io.File outputDir) {
        java.lang.String baseName = getBaseFileName(inputFile.getName());
        java.io.File outputFile = new java.io.File(
                outputDir, baseName + ".m4a");
        java.io.File errorFile = new java.io.File(
                outputDir, getString(myzxapp.mp9.R.string.fail_prefix) + baseName + ".m4a");
        try {
            boolean success = extractAudio(inputFile.getAbsolutePath(), outputFile.getAbsolutePath());
            if (success) {
                updateProgress();
            } else {
                deleteFileIfExists(outputFile);
                updateProgress();
            }
        } catch (java.lang.Exception e) {
            handleExtractionFailure(outputFile, errorFile);
            updateProgress();
        }
    }

    private void processFilesInParallel(java.util.List<java.io.File> mp4Files, java.io.File outputDir) {
        int threads = Math.max(2, java.lang.Runtime.getRuntime().availableProcessors());
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(threads);
        try {
            for (java.io.File file : mp4Files) {
                executor.submit(() -> processFile(file, outputDir));
            }
            executor.shutdown();
            while (!executor.isTerminated()) {
                try {
                    java.lang.Thread.sleep(100);
                } catch (java.lang.InterruptedException e) {
                    java.lang.Thread.currentThread().interrupt();
                    break;
                }
            }
        } catch (java.lang.InterruptedException e) {
            java.lang.Thread.currentThread().interrupt();
        }
    }

    private void releaseMediaResources(android.media.MediaMuxer muxer, android.media.MediaExtractor extractor) {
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

    private void requestStoragePermission() {
        statusText.setText(getString(myzxapp.mp9.R.string.status_need_permission));
        progressBar.setVisibility(8 /* View.GONE */);
        android.content.Intent intent;
        try {
            intent = new android.content.Intent(
                    "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION");
            java.lang.StringBuilder dataUri = new java.lang.StringBuilder()
                    .append("package:")
                    .append(getPackageName());
            intent.setData(android.net.Uri.parse(dataUri.toString()));
            startActivityForResult(intent, REQUEST_CODE_STORAGE);
        } catch (java.lang.Exception e) {
            startActivityForResult(new android.content.Intent(
                    "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"),
                    REQUEST_CODE_STORAGE);
        }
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

    private void startConversion() {
        progressBar.setVisibility(0 /* View.VISIBLE */);
        statusText.setText(getString(myzxapp.mp9.R.string.status_scanning));
        new java.lang.Thread(() -> {
            java.util.List<java.io.File> mp4Files = scanMp4Files();
            if (mp4Files.isEmpty()) {
                runOnUiThread(() -> showNoFilesStatus());
                return;
            }
            totalFiles = mp4Files.size();
            completedCount.set(0);
            runOnUiThread(this::updateStatus);
            java.io.File outputDir = createOutputDirectory();
            if (outputDir == null) {
                runOnUiThread(() -> showCreateDirectoryFailure());
                return;
            }
            processFilesInParallel(mp4Files, outputDir);
            runOnUiThread(this::showConversionDone);
        }).start();
    }

    private void showNoFilesStatus() {
        statusText.setText(getString(myzxapp.mp9.R.string.status_no_files));
        progressBar.setVisibility(8 /* View.GONE */);
    }

    private void showCreateDirectoryFailure() {
        statusText.setText("创建输出目录失败");
        progressBar.setVisibility(8 /* View.GONE */);
    }

    private void showConversionDone() {
        statusText.setText(String.format(
                getString(myzxapp.mp9.R.string.status_done_format), totalFiles));
        progressBar.setVisibility(8 /* View.GONE */);
        Toast.makeText(this, getString(myzxapp.mp9.R.string.toast_done), Toast.LENGTH_SHORT).show();
    }

    private void updateProgress() {
        runOnUiThread(() -> {
            completedCount.incrementAndGet();
            updateStatus();
        });
    }

    private void updateStatus() {
        statusText.setText(String.format(
                getString(myzxapp.mp9.R.string.status_progress_format),
                completedCount.get(), totalFiles));
    }

    @Override // android.app.Activity
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CODE_STORAGE) {
            return;
        }
        if (!checkStoragePermission()) {
            statusText.setText(getString(myzxapp.mp9.R.string.status_permission_denied));
            progressBar.setVisibility(8 /* View.GONE */);
            Toast.makeText(this,
                    getString(myzxapp.mp9.R.string.toast_permission_required),
                    Toast.LENGTH_LONG).show();
            return;
        }
        startConversion();
    }

    @Override // android.app.Activity
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(myzxapp.mp9.R.layout.activity_main);
        initViews();
        loadCustomFont();
        if (checkStoragePermission()) {
            startConversion();
        } else {
            requestStoragePermission();
        }
    }
}