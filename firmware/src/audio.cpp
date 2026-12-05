// Leitura do microfone e análise de frequência (FFT), rodando no núcleo 0.
#include "shared.h"
#include <driver/i2s.h>
#include <arduinoFFT.h>
#include <math.h>

#define SAMPLES 512
#define SRATE 22050

AudioData audioData;
bool audioRunning = false;
static TaskHandle_t audioHandle = NULL;
static volatile bool audioPaused = false;

static float vReal[SAMPLES];
static float vImag[SAMPLES];
static ArduinoFFT<float> fft(vReal, vImag, SAMPLES, SRATE);
static int32_t raw32[SAMPLES];
static uint16_t bandEdge[NUM_BANDS + 1];

static bool startI2S() {
  if (audioCfg.type == 0 || audioCfg.pinData < 0) return false;

  i2s_config_t c = {};
  c.sample_rate = SRATE;
  c.dma_buf_count = 4;
  c.dma_buf_len = 512;
  c.use_apll = false;
  c.intr_alloc_flags = ESP_INTR_FLAG_LEVEL1;
  c.channel_format = audioCfg.channel ? I2S_CHANNEL_FMT_ONLY_RIGHT : I2S_CHANNEL_FMT_ONLY_LEFT;
  c.communication_format = I2S_COMM_FORMAT_STAND_I2S;

  i2s_pin_config_t p = {};
  p.mck_io_num = I2S_PIN_NO_CHANGE;
  p.bck_io_num = I2S_PIN_NO_CHANGE;
  p.ws_io_num = I2S_PIN_NO_CHANGE;
  p.data_out_num = I2S_PIN_NO_CHANGE;
  p.data_in_num = audioCfg.pinData;

  if (audioCfg.type == 1) {  // PDM
    c.mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX | I2S_MODE_PDM);
    c.bits_per_sample = I2S_BITS_PER_SAMPLE_16BIT;
    p.ws_io_num = audioCfg.pinClk;
  } else {                   // I2S padrão (INMP441 e parecidos)
    c.mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX);
    c.bits_per_sample = I2S_BITS_PER_SAMPLE_32BIT;
    p.bck_io_num = audioCfg.pinClk;
    p.ws_io_num = audioCfg.pinWs;
  }

  if (i2s_driver_install(I2S_NUM_0, &c, 0, NULL) != ESP_OK) return false;
  if (i2s_set_pin(I2S_NUM_0, &p) != ESP_OK) {
    i2s_driver_uninstall(I2S_NUM_0);
    return false;
  }
  return true;
}

static void audioTask(void*) {
  int16_t* raw16 = (int16_t*)raw32;
  float dc = 0;
  float volPeak = 0.02f;
  float bandPeak = 0.02f;
  float bassAvg = 0.05f;
  float bandsTmp[NUM_BANDS];

  for (;;) {
    size_t br = 0;
    int n;
    if (audioCfg.type == 1) {
      i2s_read(I2S_NUM_0, raw16, SAMPLES * sizeof(int16_t), &br, portMAX_DELAY);
      n = br / sizeof(int16_t);
    } else {
      i2s_read(I2S_NUM_0, raw32, SAMPLES * sizeof(int32_t), &br, portMAX_DELAY);
      n = br / sizeof(int32_t);
    }

    const float g = audioCfg.gain / 40.0f;
    double sum = 0;
    for (int i = 0; i < SAMPLES; i++) {
      float v = 0;
      if (i < n) {
        if (audioCfg.type == 1) v = raw16[i] / 32768.0f;
        else v = (raw32[i] >> 14) / 131072.0f;
      }
      dc += 0.002f * (v - dc);
      v = (v - dc) * g;
      vReal[i] = v;
      vImag[i] = 0;
      sum += (double)v * v;
    }
    float rms = sqrtf(sum / SAMPLES);
    audioData.raw = rms;

    const float thr = audioCfg.squelch / 1000.0f;
    bool silent = rms < thr;

    fft.windowing(FFTWindow::Hamming, FFTDirection::Forward);
    fft.compute(FFTDirection::Forward);
    fft.complexToMagnitude();

    float maxBand = 0;
    for (int b = 0; b < NUM_BANDS; b++) {
      float acc = 0;
      int from = bandEdge[b], to = bandEdge[b + 1];
      for (int k = from; k < to; k++) acc += vReal[k];
      float amp = acc / (to - from) / (SAMPLES / 4.0f);
      // agudos têm menos energia: compensa um pouco
      amp *= 1.0f + b * 0.12f;
      bandsTmp[b] = silent ? 0 : amp;
      if (bandsTmp[b] > maxBand) maxBand = bandsTmp[b];
    }

    float vol;
    if (audioCfg.agc) {
      volPeak = fmaxf(rms, volPeak * 0.997f);
      if (volPeak < 0.004f) volPeak = 0.004f;
      bandPeak = fmaxf(maxBand, bandPeak * 0.997f);
      if (bandPeak < 0.004f) bandPeak = 0.004f;
      vol = silent ? 0 : rms / volPeak;
      for (int b = 0; b < NUM_BANDS; b++) bandsTmp[b] /= bandPeak;
    } else {
      vol = silent ? 0 : rms * 3.0f;
      for (int b = 0; b < NUM_BANDS; b++) bandsTmp[b] *= 4.0f;
    }

    uint8_t dom = 0;
    float domV = 0;
    for (int b = 0; b < NUM_BANDS; b++) {
      float v = fminf(bandsTmp[b], 1.0f);
      audioData.bands[b] = v;
      if (v > domV) { domV = v; dom = b; }
    }
    audioData.vol = fminf(vol, 1.0f);
    if (domV > 0.05f) audioData.domBand = dom;

    float bass = (audioData.bands[0] + audioData.bands[1] + audioData.bands[2]) / 3.0f;
    float treble = 0;
    for (int b = 10; b < NUM_BANDS; b++) treble += audioData.bands[b];
    treble /= (NUM_BANDS - 10);
    audioData.bass = bass;
    audioData.treble = treble;

    bassAvg = bassAvg * 0.95f + bass * 0.05f;
    uint32_t now = millis();
    if (bass > bassAvg * 1.45f && bass > 0.18f && now - audioData.lastBeatMs > 140) {
      audioData.lastBeatMs = now;
      audioData.beatCount++;
    }
    // garante tempo livre pro núcleo 0 (Wi-Fi e watchdog)
    vTaskDelay(1);
  }
}

void audioPause(bool pause) {
  if (!audioRunning || !audioHandle || pause == audioPaused) return;
  audioPaused = pause;
  if (pause) {
    vTaskSuspend(audioHandle);
    i2s_stop(I2S_NUM_0);
    memset(&audioData, 0, sizeof(audioData));
  } else {
    i2s_start(I2S_NUM_0);
    vTaskResume(audioHandle);
  }
}

void audioBegin() {
  memset(&audioData, 0, sizeof(audioData));
  // 16 faixas em escala logarítmica, de ~43 Hz (bin 1) até ~10 kHz (bin 232)
  for (int b = 0; b <= NUM_BANDS; b++) {
    int e = (int)roundf(powf(232.0f, (float)b / NUM_BANDS));
    if (b > 0 && e <= bandEdge[b - 1]) e = bandEdge[b - 1] + 1;
    bandEdge[b] = e;
  }
  audioRunning = startI2S();
  if (audioRunning) {
    xTaskCreatePinnedToCore(audioTask, "audio", 8192, NULL, 1, &audioHandle, 0);
  }
}
