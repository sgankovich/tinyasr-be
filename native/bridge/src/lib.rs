#![deny(unsafe_op_in_unsafe_fn)]

use std::ffi::{CStr, CString};
use std::fs::File;
use std::io::{self, Read};
use std::os::raw::c_char;
use std::path::Path;
use std::ptr;

use tinyasr::{Models, Transcription, Word};

const PCM_CHUNK_BYTES: usize = 16_384;

fn append_words(output: &mut String, words: &[Word]) {
    for word in words {
        if word.text.is_empty() {
            continue;
        }
        let needs_space = !output.is_empty()
            && !word.join
            && !output.chars().last().is_some_and(char::is_whitespace)
            && !word.text.chars().next().is_some_and(char::is_whitespace);
        if needs_space {
            output.push(' ');
        }
        output.push_str(&word.text);
    }
}

#[allow(clippy::chunks_exact_to_as_chunks)]
fn decode_pcm(bytes: &[u8], samples: &mut Vec<f32>) {
    samples.clear();
    samples.extend(
        bytes
            .chunks_exact(2)
            .map(|pair| i16::from_le_bytes([pair[0], pair[1]]) as f32 / 32_768.0),
    );
}

fn transcribe(
    model_path: &Path,
    vad_path: &Path,
    pcm_path: &Path,
    language: &str,
) -> Result<String, String> {
    let models = Models::load_file(model_path, vad_path)
        .map_err(|error| format!("TinyASR model load failed: {error}"))?;
    let mut transcription = Transcription::new(&models, language, tinyasr::DEFAULT_BEAM)
        .map_err(|error| format!("TinyASR transcription init failed: {error}"))?;
    let mut pcm =
        File::open(pcm_path).map_err(|error| format!("Cannot open PCM recording: {error}"))?;
    let mut bytes = [0_u8; PCM_CHUNK_BYTES];
    let mut samples = Vec::with_capacity(PCM_CHUNK_BYTES / 2);
    let mut output = String::new();

    loop {
        let mut used = 0;
        while used < bytes.len() {
            match pcm.read(&mut bytes[used..]) {
                Ok(0) => break,
                Ok(count) => used += count,
                Err(error) if error.kind() == io::ErrorKind::Interrupted => {}
                Err(error) => return Err(format!("Cannot read PCM recording: {error}")),
            }
        }
        if used == 0 {
            break;
        }
        if used % 2 != 0 {
            return Err("PCM recording has an incomplete 16-bit sample".to_string());
        }

        decode_pcm(&bytes[..used], &mut samples);
        transcription.push(&samples);
        for words in transcription.by_ref() {
            append_words(&mut output, &words);
        }

        if used < bytes.len() {
            break;
        }
    }

    transcription.finish();
    for words in transcription {
        append_words(&mut output, &words);
    }
    Ok(output)
}

unsafe fn argument<'a>(value: *const c_char, name: &str) -> Result<&'a str, String> {
    if value.is_null() {
        return Err(format!("Missing {name}"));
    }
    unsafe { CStr::from_ptr(value) }
        .to_str()
        .map_err(|_| format!("{name} is not valid UTF-8"))
}

fn write_error(error: *mut c_char, error_len: usize, message: &str) {
    if error.is_null() || error_len == 0 {
        return;
    }
    let message = message.replace('\0', " ");
    let bytes = message.as_bytes();
    let length = bytes.len().min(error_len - 1);
    unsafe {
        ptr::copy_nonoverlapping(bytes.as_ptr(), error.cast::<u8>(), length);
        *error.add(length) = 0;
    }
}

#[allow(clippy::missing_safety_doc)]
#[unsafe(no_mangle)]
pub unsafe extern "C" fn tinyasr_dictation_transcribe(
    model_path: *const c_char,
    vad_path: *const c_char,
    pcm_path: *const c_char,
    language: *const c_char,
    error: *mut c_char,
    error_len: usize,
) -> *mut c_char {
    let result = (|| {
        let model = unsafe { argument(model_path, "model path")? };
        let vad = unsafe { argument(vad_path, "VAD path")? };
        let pcm = unsafe { argument(pcm_path, "PCM path")? };
        let language = unsafe { argument(language, "language")? };
        transcribe(Path::new(model), Path::new(vad), Path::new(pcm), language)
    })();

    match result {
        Ok(text) => match CString::new(text) {
            Ok(text) => text.into_raw(),
            Err(_) => {
                write_error(error, error_len, "Recognized text contains a NUL byte");
                ptr::null_mut()
            }
        },
        Err(message) => {
            write_error(error, error_len, &message);
            ptr::null_mut()
        }
    }
}

#[allow(clippy::missing_safety_doc)]
#[unsafe(no_mangle)]
pub unsafe extern "C" fn tinyasr_dictation_string_free(text: *mut c_char) {
    if !text.is_null() {
        unsafe { drop(CString::from_raw(text)) };
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn word(text: &str, join: bool) -> Word {
        Word {
            text: text.to_string(),
            start: 0.0,
            end: 0.1,
            join,
        }
    }

    #[test]
    fn joins_words_and_honors_join_flag() {
        let words = vec![
            word("Прывітанне", false),
            word("свет", false),
            word("!", true),
        ];
        let mut output = String::new();
        append_words(&mut output, &words);
        assert_eq!(output, "Прывітанне свет!");
    }

    #[test]
    fn preserves_existing_whitespace() {
        let words = vec![
            word("Першы", false),
            word("\nДругі", true),
            word("радок", false),
        ];
        let mut output = String::new();
        append_words(&mut output, &words);
        assert_eq!(output, "Першы\nДругі радок");
    }

    #[test]
    fn decodes_little_endian_pcm16() {
        let bytes = [0x00, 0x80, 0x00, 0x00, 0xff, 0x7f];
        let mut samples = Vec::new();
        decode_pcm(&bytes, &mut samples);
        assert_eq!(samples.len(), 3);
        assert_eq!(samples[0], -1.0);
        assert_eq!(samples[1], 0.0);
        assert!((samples[2] - 32_767.0 / 32_768.0).abs() < f32::EPSILON);
    }

    #[test]
    #[ignore]
    fn real_models_transcribe_silence() {
        let model_dir = std::env::var("TINYASR_TEST_MODEL_DIR")
            .expect("TINYASR_TEST_MODEL_DIR must point to downloaded models");
        let model_dir = Path::new(&model_dir);
        let pcm_path = std::env::temp_dir().join(format!(
            "tinyasr-dictation-silence-{}.pcm",
            std::process::id()
        ));
        std::fs::write(&pcm_path, vec![0_u8; 32_000]).unwrap();

        for language in ["be", "ru", "en"] {
            let model = if language == "be" {
                model_dir.join("be.tzf")
            } else {
                model_dir.join("en-ru-uk.tzf")
            };
            let result = transcribe(
                &model,
                &model_dir.join("silero_vad.onnx"),
                &pcm_path,
                language,
            );
            let text = result.unwrap();
            assert!(text.is_empty(), "{language}: {text}");
        }

        std::fs::remove_file(pcm_path).unwrap();
    }
}
