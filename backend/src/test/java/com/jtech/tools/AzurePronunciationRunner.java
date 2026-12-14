package com.jtech.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.service.AzurePronunciationClient;
import org.springframework.web.server.ResponseStatusException;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;

/**
 * Manual tool: scores a local WAV recording with Azure pronunciation assessment, following the same
 * flow as SpeakingService (free recognition first, then assessment), and prints the result.
 *
 * <p>Args: {@code <path-to.wav> [reference text]}. Without a reference text the recording is scored
 * against what Azure recognised. Needs env vars AZURE_SPEECH_KEY and AZURE_SPEECH_REGION.
 * Audio that is not 16 kHz mono 16-bit PCM is converted before upload.
 */
public final class AzurePronunciationRunner {
    private static final AudioFormat AZURE_FORMAT = new AudioFormat(16000f, 16, 1, true, false);

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args[0].isBlank()) {
            System.err.println("Cách dùng: AzurePronunciationRunner <file.wav> [câu tham chiếu]");
            System.exit(1);
        }
        File file = new File(args[0]);
        if (!file.isFile()) {
            System.err.println("Không tìm thấy file: " + file.getAbsolutePath());
            System.exit(1);
        }
        String reference = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)).trim() : "";

        var client = new AzurePronunciationClient(new ObjectMapper(),
                env("AZURE_SPEECH_KEY"), env("AZURE_SPEECH_REGION"), "ja-JP");
        if (!client.configured()) {
            System.err.println("Thiếu biến môi trường AZURE_SPEECH_KEY hoặc AZURE_SPEECH_REGION.");
            System.exit(1);
        }

        byte[] wav = toAzureWav(file);
        System.out.println("File         : " + file.getAbsolutePath() + " (" + wav.length + " bytes sau chuyển đổi)");

        try {
            String spoken = client.recognize(wav);
            System.out.println("Nhận dạng    : " + (spoken == null ? "(không nghe thấy giọng nói)" : spoken));
            if (spoken == null) return;

            String target = reference.isEmpty() ? spoken : reference;
            System.out.println("Tham chiếu   : " + target);

            var result = client.assess(wav, target);
            if (result == null || result.words().isEmpty()) {
                System.out.println("Azure không trả về kết quả chấm (không nhận dạng được giọng nói).");
                return;
            }
            System.out.println("Hiển thị     : " + result.recognizedText());
            System.out.println();
            System.out.printf("PronScore    : %6.1f%n", result.pronScore());
            System.out.printf("Accuracy     : %6.1f%n", result.accuracy());
            System.out.printf("Fluency      : %6.1f%n", result.fluency());
            System.out.printf("Completeness : %6.1f%n", result.completeness());
            System.out.println();
            System.out.println("Điểm từng từ:");
            for (var word : result.words())
                System.out.printf("  %-12s %6.1f%n", word.text(), word.accuracy());
        } catch (ResponseStatusException e) {
            // The client logs Azure's HTTP status and body; this adds the user-facing message.
            System.err.println("Lỗi " + e.getStatusCode() + ": " + e.getReason());
            System.exit(2);
        }
    }

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value.trim();
    }

    /** Returns the file as 16 kHz mono 16-bit little-endian PCM WAV, converting when needed. */
    private static byte[] toAzureWav(File file) throws IOException {
        try (AudioInputStream source = AudioSystem.getAudioInputStream(file)) {
            AudioInputStream pcm = matches(source.getFormat()) ? source : convert(source);
            byte[] samples = pcm.readAllBytes();
            var sized = new AudioInputStream(new ByteArrayInputStream(samples), AZURE_FORMAT,
                    samples.length / AZURE_FORMAT.getFrameSize());
            var out = new ByteArrayOutputStream();
            AudioSystem.write(sized, AudioFileFormat.Type.WAVE, out);
            return out.toByteArray();
        } catch (UnsupportedAudioFileException e) {
            throw new IOException("File không phải WAV đọc được (mp3/m4a cần đổi sang WAV trước): " + file, e);
        }
    }

    private static boolean matches(AudioFormat f) {
        return f.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED) && f.getSampleRate() == 16000f
                && f.getChannels() == 1 && f.getSampleSizeInBits() == 16 && !f.isBigEndian();
    }

    private static AudioInputStream convert(AudioInputStream source) throws IOException {
        AudioFormat in = source.getFormat();
        System.out.println("Chuyển đổi   : " + in + " -> " + AZURE_FORMAT);
        try {
            // Decode to signed 16-bit PCM at the original rate/channels, then resample and downmix.
            var decoded = new AudioFormat(in.getSampleRate(), 16, in.getChannels(), true, false);
            AudioInputStream step = AudioSystem.getAudioInputStream(decoded, source);
            return AudioSystem.getAudioInputStream(AZURE_FORMAT, step);
        } catch (IllegalArgumentException e) {
            throw new IOException("JDK không chuyển được định dạng " + in + " sang 16 kHz mono. "
                    + "Hãy đổi file trước, ví dụ: ffmpeg -i in.wav -ar 16000 -ac 1 -sample_fmt s16 out.wav", e);
        }
    }
}
