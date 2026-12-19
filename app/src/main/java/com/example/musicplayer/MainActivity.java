package com.example.musicplayer;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int PERMISSION_REQUEST_CODE = 100;

    // مدل نگهداری اطلاعات هر آهنگ از حافظه گوشی
    private static class Song {
        Uri uri;
        String title;
        String artist;

        Song(Uri uri, String title, String artist) {
            this.uri = uri;
            this.title = title;
            this.artist = artist;
        }
    }

    // متغیرهای UI
    private ImageView imgAlbumArt;
    private TextView txtSongTitle, txtArtistName, txtCurrentTime, txtTotalTime;
    private SeekBar seekBarProgress;
    private Button btnPrev, btnNext;
    private ImageButton btnPlayPause;

    // متغیرهای کنترلی موزیک‌پلیر
    private MediaPlayer mediaPlayer;
    private final List<Song> songList = new ArrayList<>();
    private int currentTrackIndex = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupClickListeners();
        setupSeekBar();

        // بررسی و گرفتن مجوز دسترسی به حافظه در زمان اجرا
        checkPermissionAndLoadSongs();
    }

    private void initViews() {
        imgAlbumArt = findViewById(R.id.imgAlbumArt);
        txtSongTitle = findViewById(R.id.txtSongTitle);
        txtArtistName = findViewById(R.id.txtArtistName);
        txtCurrentTime = findViewById(R.id.txtCurrentTime);
        txtTotalTime = findViewById(R.id.txtTotalTime);
        seekBarProgress = findViewById(R.id.seekBarProgress);
        btnPrev = findViewById(R.id.btnPrev);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnNext = findViewById(R.id.btnNext);
    }

    private void checkPermissionAndLoadSongs() {
        String permission;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permission = Manifest.permission.READ_MEDIA_AUDIO;
        } else {
            permission = Manifest.permission.READ_EXTERNAL_STORAGE;
        }

        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            loadSongsFromDevice();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{permission}, PERMISSION_REQUEST_CODE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadSongsFromDevice();
            } else {
                txtSongTitle.setText("مجوز رد شد");
                txtArtistName.setText("برای پخش آهنگ، اجازه دسترسی به صدا را بدهید");
                Toast.makeText(this, "اجازه دسترسی به فایل‌های صوتی داده نشد", Toast.LENGTH_LONG).show();
            }
        }
    }

    /**
     * خواندن تمام فایل‌های صوتی موجود در حافظه گوشی با استفاده از MediaStore
     */
    private void loadSongsFromDevice() {
        songList.clear();
        ContentResolver resolver = getContentResolver();
        Uri audioUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST
        };

        // فقط فایل‌هایی که موزیک هستند (نه صدای نوتیفیکیشن یا ضبط کوتاه)
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";

        try (Cursor cursor = resolver.query(audioUri, projection, selection, null, MediaStore.Audio.Media.TITLE + " ASC")) {
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                int artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    String title = cursor.getString(titleColumn);
                    String artist = cursor.getString(artistColumn);

                    Uri contentUri = ContentUris.withAppendedId(audioUri, id);
                    if (artist == null || artist.equals("<unknown>")) {
                        artist = "خواننده نامشخص";
                    }

                    songList.add(new Song(contentUri, title, artist));
                }
            }
        }

        if (songList.isEmpty()) {
            txtSongTitle.setText("آهنگی پیدا نشد");
            txtArtistName.setText("فایل صوتی در حافظه گوشی وجود ندارد");
            btnPlayPause.setEnabled(false);
            btnNext.setEnabled(false);
            btnPrev.setEnabled(false);
        } else {
            btnPlayPause.setEnabled(true);
            btnNext.setEnabled(true);
            btnPrev.setEnabled(true);
            loadTrack(currentTrackIndex, false);
        }
    }

    private void loadTrack(int index, boolean autoPlay) {
        if (songList.isEmpty()) return;

        if (mediaPlayer != null) {
            handler.removeCallbacksAndMessages(null);
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }

        Song currentSong = songList.get(index);
        txtSongTitle.setText(currentSong.title);
        txtArtistName.setText(currentSong.artist);
        loadAlbumArt(currentSong.uri);

        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setDataSource(this, currentSong.uri);
            mediaPlayer.prepare();

            int duration = mediaPlayer.getDuration();
            seekBarProgress.setMax(duration);
            seekBarProgress.setProgress(0);
            txtTotalTime.setText(formatTime(duration));
            txtCurrentTime.setText("00:00");

            mediaPlayer.setOnCompletionListener(mp -> playNextTrack());

            if (autoPlay) {
                mediaPlayer.start();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
                updateSeekBar();
            } else {
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
            }
        } catch (IOException e) {
            e.printStackTrace();
            Toast.makeText(this, "خطا در پخش این فایل", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadAlbumArt(Uri songUri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, songUri);
            byte[] artBytes = retriever.getEmbeddedPicture();

            if (artBytes != null) {
                Bitmap bitmap = BitmapFactory.decodeByteArray(artBytes, 0, artBytes.length);
                imgAlbumArt.setImageBitmap(bitmap);
            } else {
                // اگر آهنگ کاور نداشت، تصویر پیش‌فرض را نمایش بده
                imgAlbumArt.setImageResource(android.R.drawable.ic_media_play);
            }
        } catch (Exception e) {
            e.printStackTrace();
            imgAlbumArt.setImageResource(android.R.drawable.ic_media_play);
        } finally {
            try {
                retriever.release();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private void setupClickListeners() {
        btnPlayPause.setOnClickListener(v -> {
            if (mediaPlayer == null || songList.isEmpty()) return;
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play);
            } else {
                mediaPlayer.start();
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause);
                updateSeekBar();
            }
        });

        btnNext.setOnClickListener(v -> playNextTrack());

        btnPrev.setOnClickListener(v -> {
            if (songList.isEmpty()) return;
            currentTrackIndex = (currentTrackIndex - 1 + songList.size()) % songList.size();
            loadTrack(currentTrackIndex, true);
        });
    }

    private void playNextTrack() {
        if (songList.isEmpty()) return;
        currentTrackIndex = (currentTrackIndex + 1) % songList.size();
        loadTrack(currentTrackIndex, true);
    }

    private void setupSeekBar() {
        seekBarProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null) {
                    mediaPlayer.seekTo(progress);
                    txtCurrentTime.setText(formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private void updateSeekBar() {
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            int currentPosition = mediaPlayer.getCurrentPosition();
            seekBarProgress.setProgress(currentPosition);
            txtCurrentTime.setText(formatTime(currentPosition));
            handler.postDelayed(this::updateSeekBar, 500);
        }
    }

    private String formatTime(int milliseconds) {
        int seconds = (milliseconds / 1000) % 60;
        int minutes = (milliseconds / (1000 * 60));
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (mediaPlayer != null) {
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }
}