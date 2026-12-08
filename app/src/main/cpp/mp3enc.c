// Small wrapper around LAME so the JNI layer stays tiny and the encoder can be tested on a PC.
#include <stdlib.h>
#include "mp3enc.h"
#include "lame.h"

void *mp3_open(int sample_rate, int channels, int bitrate_kbps) {
    lame_global_flags *gf = lame_init();
    if (gf == NULL) return NULL;
    lame_set_in_samplerate(gf, sample_rate);
    lame_set_num_channels(gf, channels == 1 ? 1 : 2);
    lame_set_mode(gf, channels == 1 ? MONO : JOINT_STEREO);
    lame_set_brate(gf, bitrate_kbps);
    lame_set_quality(gf, 5); // 0 = best/slowest, 9 = worst/fastest; 5 is a good phone default
    lame_set_write_id3tag_automatic(gf, 0);
    if (lame_init_params(gf) < 0) {
        lame_close(gf);
        return NULL;
    }
    return gf;
}

int mp3_encode(void *h, const short *pcm, int frames, int channels, unsigned char *out, int out_size) {
    lame_global_flags *gf = (lame_global_flags *) h;
    if (channels == 1) {
        return lame_encode_buffer(gf, pcm, pcm, frames, out, out_size);
    }
    return lame_encode_buffer_interleaved(gf, (short *) pcm, frames, out, out_size);
}

int mp3_flush(void *h, unsigned char *out, int out_size) {
    return lame_encode_flush((lame_global_flags *) h, out, out_size);
}

void mp3_close(void *h) {
    if (h != NULL) lame_close((lame_global_flags *) h);
}
