#ifndef TINYASR_DICTATION_H
#define TINYASR_DICTATION_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

char *tinyasr_dictation_transcribe(const char *model_path, const char *vad_path,
                                   const char *pcm_path, const char *language,
                                   char *err, size_t err_len);
void tinyasr_dictation_string_free(char *text);

#ifdef __cplusplus
}
#endif

#endif
