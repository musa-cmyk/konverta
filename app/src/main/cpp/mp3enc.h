#ifndef KONVERTA_MP3ENC_H
#define KONVERTA_MP3ENC_H

void *mp3_open(int sample_rate, int channels, int bitrate_kbps);
int mp3_encode(void *h, const short *pcm, int frames, int channels, unsigned char *out, int out_size);
int mp3_flush(void *h, unsigned char *out, int out_size);
void mp3_close(void *h);

#endif
