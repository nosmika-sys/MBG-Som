// MBG Som LED — firmware próprio para o Gledopto GL-C-016WL-D
#include "shared.h"
#include <WiFi.h>
#include <WebServer.h>
#include <LittleFS.h>
#include <Update.h>
#include <ArduinoJson.h>

HwConfig hw;
AudioConfig audioCfg;
WifiConfig wifiCfg;
Zone zones[MAX_ZONES];
uint8_t zoneCount = 0;
bool powerOn = true;
uint8_t masterBri = 160;

static CRGB leds[MAX_LEDS];
static CRGB outBuf[MAX_LEDS];
static WebServer server(80);

static bool stateDirty = false;
static uint32_t dirtySince = 0;
static uint32_t rebootAt = 0;
static uint32_t lastFrame = 0;
static bool updateOk = false;
static bool staTrying = false;
static uint32_t staSince = 0;
static bool otaActive = false;      // durante a atualização: sem efeitos e sem microfone (deixa a CPU pro Wi-Fi e pra flash)
static uint32_t otaLastData = 0;

static const char* fwVersion() {
  const char* v = FW_VERSION;
  return (v && v[0]) ? v : "dev";
}

// ---------------------------------------------------------------- padrões

static void defaultZone(Zone& z, uint8_t idx) {
  memset(&z, 0, sizeof(Zone));
  snprintf(z.name, sizeof(z.name), "Zona %d", idx + 1);
  z.start = 0;
  z.count = hw.ledCount;
  z.fx = 2;
  z.sx = 128;
  z.ix = 128;
  z.bri = 255;
  z.col[0] = CRGB(255, 0, 0);
  z.col[1] = CRGB(0, 255, 0);
  z.col[2] = CRGB(0, 0, 255);
  z.on = true;
}

static void defaults() {
  hw.ledCount = 60;
  hw.dataPin = 16;
  hw.order = 0;
  hw.relayPin = 12;
  hw.relayActiveHigh = true;
  hw.mAPerLed = 15;
  hw.maxmA = 4000;

  audioCfg.type = 1;
  audioCfg.pinData = 32;
  audioCfg.pinClk = 15;
  audioCfg.pinWs = -1;
  audioCfg.channel = 0;
  audioCfg.gain = 40;
  audioCfg.squelch = 10;
  audioCfg.agc = true;

  strlcpy(wifiCfg.apName, "MBG-Som-LED", sizeof(wifiCfg.apName));
  strlcpy(wifiCfg.apPass, "mbgsom123", sizeof(wifiCfg.apPass));
  wifiCfg.staSsid[0] = 0;
  wifiCfg.staPass[0] = 0;

  zoneCount = 1;
  defaultZone(zones[0], 0);
  strlcpy(zones[0].name, "Fita toda", sizeof(zones[0].name));
}

static void clampZone(Zone& z) {
  if (z.start >= hw.ledCount) { z.start = 0; z.count = 0; }
  if ((uint32_t)z.start + z.count > hw.ledCount) z.count = hw.ledCount - z.start;
  if (z.fx >= EFFECT_COUNT) z.fx = 0;
  if (z.mw > 64) z.mw = 64;
}

// ---------------------------------------------------------------- JSON

static void zoneToJson(JsonObject o, const Zone& z, int id) {
  o["id"] = id;
  o["n"] = z.name;
  o["start"] = z.start;
  o["count"] = z.count;
  o["fx"] = z.fx;
  o["sx"] = z.sx;
  o["ix"] = z.ix;
  o["bri"] = z.bri;
  o["on"] = z.on;
  o["rev"] = z.rev;
  o["mi"] = z.mir;
  o["mw"] = z.mw;
  o["ms"] = z.ms;
  o["mc"] = z.mc;
  JsonArray c = o["col"].to<JsonArray>();
  for (int k = 0; k < 3; k++) {
    JsonArray cc = c.add<JsonArray>();
    cc.add(z.col[k].r);
    cc.add(z.col[k].g);
    cc.add(z.col[k].b);
  }
}

static void zoneFromJson(JsonObjectConst o, Zone& z) {
  if (o["n"].is<const char*>()) strlcpy(z.name, o["n"].as<const char*>(), sizeof(z.name));
  if (o["start"].is<int>()) z.start = o["start"].as<uint16_t>();
  if (o["count"].is<int>()) z.count = o["count"].as<uint16_t>();
  if (o["fx"].is<int>()) z.fx = o["fx"].as<uint8_t>();
  if (o["sx"].is<int>()) z.sx = o["sx"].as<uint8_t>();
  if (o["ix"].is<int>()) z.ix = o["ix"].as<uint8_t>();
  if (o["bri"].is<int>()) z.bri = o["bri"].as<uint8_t>();
  if (o["on"].is<bool>()) z.on = o["on"].as<bool>();
  if (o["rev"].is<bool>()) z.rev = o["rev"].as<bool>();
  if (o["mi"].is<bool>()) z.mir = o["mi"].as<bool>();
  if (o["mw"].is<int>()) z.mw = o["mw"].as<uint8_t>();
  if (o["ms"].is<bool>()) z.ms = o["ms"].as<bool>();
  if (o["mc"].is<bool>()) z.mc = o["mc"].as<bool>();
  if (o["col"].is<JsonArrayConst>()) {
    JsonArrayConst c = o["col"].as<JsonArrayConst>();
    for (size_t k = 0; k < 3 && k < c.size(); k++) {
      JsonArrayConst cc = c[k].as<JsonArrayConst>();
      if (cc.size() >= 3) z.col[k] = CRGB(cc[0].as<uint8_t>(), cc[1].as<uint8_t>(), cc[2].as<uint8_t>());
    }
  }
  clampZone(z);
}

static void stateToJson(JsonDocument& doc) {
  doc["on"] = powerOn;
  doc["bri"] = masterBri;
  JsonArray arr = doc["zones"].to<JsonArray>();
  for (uint8_t i = 0; i < zoneCount; i++) zoneToJson(arr.add<JsonObject>(), zones[i], i);
}

static void replaceZones(JsonArrayConst arr) {
  uint8_t n = 0;
  for (JsonObjectConst o : arr) {
    if (n >= MAX_ZONES) break;
    defaultZone(zones[n], n);
    zoneFromJson(o, zones[n]);
    resetZoneState(n);
    n++;
  }
  zoneCount = n;
}

static void configToJson(JsonDocument& doc) {
  JsonObject h = doc["hw"].to<JsonObject>();
  h["leds"] = hw.ledCount;
  h["dataPin"] = hw.dataPin;
  h["order"] = hw.order;
  h["relayPin"] = hw.relayPin;
  h["relayHigh"] = hw.relayActiveHigh;
  h["mAPerLed"] = hw.mAPerLed;
  h["maxmA"] = hw.maxmA;

  JsonObject a = doc["audio"].to<JsonObject>();
  a["type"] = audioCfg.type;
  a["pinData"] = audioCfg.pinData;
  a["pinClk"] = audioCfg.pinClk;
  a["pinWs"] = audioCfg.pinWs;
  a["channel"] = audioCfg.channel;
  a["gain"] = audioCfg.gain;
  a["squelch"] = audioCfg.squelch;
  a["agc"] = audioCfg.agc;
  a["v"] = 2;

  JsonObject w = doc["wifi"].to<JsonObject>();
  w["apName"] = wifiCfg.apName;
  w["apPass"] = wifiCfg.apPass;
  w["staSsid"] = wifiCfg.staSsid;
  w["staPass"] = wifiCfg.staPass;
}

// devolve true se precisa reiniciar
static bool configFromJson(const JsonDocument& doc) {
  bool reboot = false;
  JsonObjectConst h = doc["hw"].as<JsonObjectConst>();
  if (!h.isNull()) {
    if (h["leds"].is<int>()) {
      uint16_t v = constrain(h["leds"].as<int>(), 1, MAX_LEDS);
      if (v != hw.ledCount) { hw.ledCount = v; reboot = true; }
    }
    if (h["dataPin"].is<int>()) {
      uint8_t v = h["dataPin"].as<int>() == 2 ? 2 : 16;
      if (v != hw.dataPin) { hw.dataPin = v; reboot = true; }
    }
    if (h["order"].is<int>()) hw.order = constrain(h["order"].as<int>(), 0, 5);
    if (h["relayPin"].is<int>()) {
      int8_t v = h["relayPin"].as<int8_t>();
      if (v != hw.relayPin) { hw.relayPin = v; reboot = true; }
    }
    if (h["relayHigh"].is<bool>()) hw.relayActiveHigh = h["relayHigh"].as<bool>();
    if (h["mAPerLed"].is<int>()) hw.mAPerLed = h["mAPerLed"].as<uint8_t>();
    if (h["maxmA"].is<int>()) hw.maxmA = h["maxmA"].as<uint16_t>();
  }
  JsonObjectConst a = doc["audio"].as<JsonObjectConst>();
  if (!a.isNull()) {
    if (a["type"].is<int>() && a["type"].as<uint8_t>() != audioCfg.type) { audioCfg.type = a["type"].as<uint8_t>(); reboot = true; }
    if (a["pinData"].is<int>() && a["pinData"].as<int8_t>() != audioCfg.pinData) { audioCfg.pinData = a["pinData"].as<int8_t>(); reboot = true; }
    if (a["pinClk"].is<int>() && a["pinClk"].as<int8_t>() != audioCfg.pinClk) { audioCfg.pinClk = a["pinClk"].as<int8_t>(); reboot = true; }
    if (a["pinWs"].is<int>() && a["pinWs"].as<int8_t>() != audioCfg.pinWs) { audioCfg.pinWs = a["pinWs"].as<int8_t>(); reboot = true; }
    if (a["channel"].is<int>() && a["channel"].as<uint8_t>() != audioCfg.channel) { audioCfg.channel = a["channel"].as<uint8_t>(); reboot = true; }
    if (a["gain"].is<int>()) audioCfg.gain = constrain(a["gain"].as<int>(), 1, 255);
    if (a["squelch"].is<int>()) audioCfg.squelch = a["squelch"].as<uint8_t>();
    if (a["agc"].is<bool>()) audioCfg.agc = a["agc"].as<bool>();
  }
  JsonObjectConst w = doc["wifi"].as<JsonObjectConst>();
  if (!w.isNull()) {
    if (w["apName"].is<const char*>() && strcmp(w["apName"].as<const char*>(), wifiCfg.apName) != 0) {
      strlcpy(wifiCfg.apName, w["apName"].as<const char*>(), sizeof(wifiCfg.apName)); reboot = true;
    }
    if (w["apPass"].is<const char*>() && strcmp(w["apPass"].as<const char*>(), wifiCfg.apPass) != 0) {
      const char* p = w["apPass"].as<const char*>();
      if (strlen(p) >= 8 || strlen(p) == 0) { strlcpy(wifiCfg.apPass, p, sizeof(wifiCfg.apPass)); reboot = true; }
    }
    if (w["staSsid"].is<const char*>() && strcmp(w["staSsid"].as<const char*>(), wifiCfg.staSsid) != 0) {
      strlcpy(wifiCfg.staSsid, w["staSsid"].as<const char*>(), sizeof(wifiCfg.staSsid)); reboot = true;
    }
    if (w["staPass"].is<const char*>() && strcmp(w["staPass"].as<const char*>(), wifiCfg.staPass) != 0) {
      strlcpy(wifiCfg.staPass, w["staPass"].as<const char*>(), sizeof(wifiCfg.staPass)); reboot = true;
    }
  }
  return reboot;
}

// ---------------------------------------------------------------- arquivos

static bool readJsonFile(const char* path, JsonDocument& doc) {
  File f = LittleFS.open(path, "r");
  if (!f) return false;
  DeserializationError e = deserializeJson(doc, f);
  f.close();
  return !e;
}

static void writeJsonFile(const char* path, JsonDocument& doc) {
  File f = LittleFS.open(path, "w");
  if (!f) return;
  serializeJson(doc, f);
  f.close();
}

static void saveConfig() {
  JsonDocument doc;
  configToJson(doc);
  writeJsonFile("/config.json", doc);
}

static void saveState() {
  JsonDocument doc;
  stateToJson(doc);
  writeJsonFile("/state.json", doc);
  stateDirty = false;
}

static void markDirty() {
  if (!stateDirty) dirtySince = millis();
  stateDirty = true;
}

static void loadAll() {
  JsonDocument c;
  if (readJsonFile("/config.json", c)) {
    configFromJson(c);
    // configuração antiga: liga o ajuste automático do microfone (novo AGC)
    if (!c["audio"]["v"].is<int>()) audioCfg.agc = true;
  }
  JsonDocument s;
  if (readJsonFile("/state.json", s)) {
    if (s["on"].is<bool>()) powerOn = s["on"].as<bool>();
    if (s["bri"].is<int>()) masterBri = s["bri"].as<uint8_t>();
    if (s["zones"].is<JsonArrayConst>() && s["zones"].size() > 0) replaceZones(s["zones"].as<JsonArrayConst>());
  }
  for (uint8_t i = 0; i < zoneCount; i++) clampZone(zones[i]);
}

// ---------------------------------------------------------------- LEDs

static void setupLeds() {
  if (hw.dataPin == 2) FastLED.addLeds<WS2812B, 2, RGB>(outBuf, hw.ledCount);
  else FastLED.addLeds<WS2812B, 16, RGB>(outBuf, hw.ledCount);
  FastLED.setBrightness(255);
  FastLED.setDither(DISABLE_DITHER);
}

static inline CRGB reorder(const CRGB& c) {
  switch (hw.order) {
    case 0: return CRGB(c.g, c.r, c.b);  // GRB
    case 1: return c;                    // RGB
    case 2: return CRGB(c.b, c.r, c.g);  // BRG
    case 3: return CRGB(c.r, c.b, c.g);  // RBG
    case 4: return CRGB(c.g, c.b, c.r);  // GBR
    default: return CRGB(c.b, c.g, c.r); // BGR
  }
}

static void updateRelay() {
  if (hw.relayPin < 0) return;
  bool active = powerOn;
  digitalWrite(hw.relayPin, (active == hw.relayActiveHigh) ? HIGH : LOW);
}

static void renderFrame() {
  uint16_t n = hw.ledCount;
  fill_solid(leds, n, CRGB::Black);
  if (powerOn) {
    for (uint8_t i = 0; i < zoneCount; i++) {
      Zone& z = zones[i];
      if (!z.on || z.count == 0 || z.start >= n) continue;
      uint16_t cnt = min<uint16_t>(z.count, n - z.start);
      renderZone(i, leds + z.start, cnt);
    }
  }
  uint32_t sum = 0;
  for (uint16_t i = 0; i < n; i++) sum += leds[i].r + leds[i].g + leds[i].b;
  uint8_t bri = powerOn ? masterBri : 0;
  if (hw.maxmA > 0 && bri > 0) {
    float mA = sum / 765.0f * hw.mAPerLed * bri / 255.0f;
    if (mA > hw.maxmA) bri = (uint8_t)(bri * (hw.maxmA / mA));
  }
  for (uint16_t i = 0; i < n; i++) {
    CRGB c = leds[i];
    c.nscale8_video(bri);
    outBuf[i] = reorder(c);
  }
  FastLED.show();
}

// ---------------------------------------------------------------- web

static void sendJson(JsonDocument& doc, int code = 200) {
  String out;
  serializeJson(doc, out);
  server.send(code, "application/json", out);
}

static bool parseBody(JsonDocument& doc) {
  if (!server.hasArg("plain")) return false;
  return !deserializeJson(doc, server.arg("plain"));
}

static void handleInfo() {
  JsonDocument doc;
  doc["name"] = "MBG Som LED";
  doc["fw"] = fwVersion();
  doc["leds"] = hw.ledCount;
  doc["maxZones"] = MAX_ZONES;
  doc["mic"] = audioRunning;
  doc["heap"] = ESP.getFreeHeap();
  doc["apIp"] = WiFi.softAPIP().toString();
  doc["staIp"] = WiFi.status() == WL_CONNECTED ? WiFi.localIP().toString() : "";
  sendJson(doc);
}

static void handleGetState() {
  JsonDocument doc;
  stateToJson(doc);
  sendJson(doc);
}

static void handlePostState() {
  JsonDocument in;
  if (!parseBody(in)) { server.send(400, "text/plain", "json"); return; }
  if (in["on"].is<bool>()) powerOn = in["on"].as<bool>();
  if (in["bri"].is<int>()) masterBri = in["bri"].as<uint8_t>();
  if (in["replace"].is<JsonArrayConst>()) replaceZones(in["replace"].as<JsonArrayConst>());
  if (in["zones"].is<JsonArrayConst>()) {
    for (JsonObjectConst o : in["zones"].as<JsonArrayConst>()) {
      int id = o["id"] | -1;
      if (id < 0 || id >= zoneCount) continue;
      uint8_t oldFx = zones[id].fx;
      bool oldMir = zones[id].mir;
      uint8_t oldMw = zones[id].mw;
      zoneFromJson(o, zones[id]);
      if (zones[id].fx != oldFx || zones[id].mir != oldMir || zones[id].mw != oldMw) resetZoneState(id);
    }
  }
  updateRelay();
  markDirty();
  JsonDocument doc;
  stateToJson(doc);
  sendJson(doc);
}

static void handleEffects() {
  JsonDocument doc;
  JsonArray arr = doc.to<JsonArray>();
  for (uint8_t i = 0; i < EFFECT_COUNT; i++) {
    JsonObject o = arr.add<JsonObject>();
    o["id"] = i;
    o["name"] = EFFECTS[i].name;
    o["audio"] = EFFECTS[i].audio;
    o["colors"] = EFFECTS[i].colors;
    o["sx"] = EFFECTS[i].speedLabel;
    o["ix"] = EFFECTS[i].intensityLabel;
    o["cat"] = EFFECTS[i].cat;
  }
  sendJson(doc);
}

static void handleGetScenes() {
  JsonDocument sc;
  readJsonFile("/scenes.json", sc);
  JsonDocument doc;
  JsonArray arr = doc.to<JsonArray>();
  for (JsonObjectConst s : sc["list"].as<JsonArrayConst>()) {
    JsonObject o = arr.add<JsonObject>();
    o["id"] = s["id"].as<int>();
    o["name"] = s["name"].as<const char*>();
  }
  sendJson(doc);
}

static void handlePostScenes() {
  JsonDocument in;
  if (!parseBody(in)) { server.send(400, "text/plain", "json"); return; }
  const char* action = in["action"] | "";
  JsonDocument sc;
  readJsonFile("/scenes.json", sc);
  if (!sc["list"].is<JsonArray>()) sc["list"].to<JsonArray>();
  JsonArray list = sc["list"].as<JsonArray>();

  if (strcmp(action, "save") == 0) {
    int id = in["id"] | 0;
    if (id <= 0) {
      id = 1;
      bool used = true;
      while (used) {
        used = false;
        for (JsonObject s : list) if ((s["id"] | 0) == id) { used = true; id++; break; }
      }
    }
    for (size_t i = 0; i < list.size(); i++) {
      if ((list[i]["id"] | 0) == id) { list.remove(i); break; }
    }
    if (list.size() >= 30) { server.send(400, "text/plain", "limite"); return; }
    JsonObject s = list.add<JsonObject>();
    s["id"] = id;
    s["name"] = in["name"] | "Cena";
    s["on"] = powerOn;
    s["bri"] = masterBri;
    JsonArray zarr = s["zones"].to<JsonArray>();
    for (uint8_t i = 0; i < zoneCount; i++) zoneToJson(zarr.add<JsonObject>(), zones[i], i);
    writeJsonFile("/scenes.json", sc);
  } else if (strcmp(action, "delete") == 0) {
    int id = in["id"] | 0;
    for (size_t i = 0; i < list.size(); i++) {
      if ((list[i]["id"] | 0) == id) { list.remove(i); break; }
    }
    writeJsonFile("/scenes.json", sc);
  } else if (strcmp(action, "apply") == 0) {
    int id = in["id"] | 0;
    for (JsonObject s : list) {
      if ((s["id"] | 0) != id) continue;
      if (s["on"].is<bool>()) powerOn = s["on"].as<bool>();
      if (s["bri"].is<int>()) masterBri = s["bri"].as<uint8_t>();
      replaceZones(s["zones"].as<JsonArrayConst>());
      updateRelay();
      markDirty();
      break;
    }
  }
  handleGetScenes();
}

static void handleGetConfig() {
  JsonDocument doc;
  configToJson(doc);
  sendJson(doc);
}

static void handlePostConfig() {
  JsonDocument in;
  if (!parseBody(in)) { server.send(400, "text/plain", "json"); return; }
  bool reboot = configFromJson(in);
  saveConfig();
  if (reboot) {
    for (uint8_t i = 0; i < zoneCount; i++) clampZone(zones[i]);
    saveState();
    rebootAt = millis() + 800;
  }
  JsonDocument doc;
  doc["ok"] = true;
  doc["reboot"] = reboot;
  sendJson(doc);
}

static void handleAudio() {
  JsonDocument doc;
  doc["mic"] = audioRunning;
  doc["vol"] = audioData.vol;
  doc["raw"] = audioData.raw;
  doc["bass"] = audioData.bass;
  doc["beat"] = audioData.beatCount;
  JsonArray b = doc["bands"].to<JsonArray>();
  for (int i = 0; i < NUM_BANDS; i++) b.add(audioData.bands[i]);
  sendJson(doc);
}

static void handleFactoryReset() {
  LittleFS.remove("/config.json");
  LittleFS.remove("/state.json");
  LittleFS.remove("/scenes.json");
  server.send(200, "application/json", "{\"ok\":true}");
  rebootAt = millis() + 800;
}

static void handleUpdateDone() {
  bool ok = updateOk && !Update.hasError();
  server.send(ok ? 200 : 500, "application/json", ok ? "{\"ok\":true}" : "{\"ok\":false}");
  if (ok) {
    saveState();
    rebootAt = millis() + 800;
  }
}

static void otaStop() {
  otaActive = false;
  audioPause(false);
}

static void handleUpdateUpload() {
  HTTPUpload& up = server.upload();
  if (up.status == UPLOAD_FILE_START) {
    otaActive = true;
    otaLastData = millis();
    audioPause(true);
    fill_solid(outBuf, hw.ledCount, CRGB::Black);
    FastLED.show();
    updateOk = Update.begin(UPDATE_SIZE_UNKNOWN);
  } else if (up.status == UPLOAD_FILE_WRITE) {
    otaLastData = millis();
    if (updateOk && Update.write(up.buf, up.currentSize) != up.currentSize) updateOk = false;
  } else if (up.status == UPLOAD_FILE_END) {
    if (updateOk) updateOk = Update.end(true);
    if (!updateOk) otaStop();
  } else if (up.status == UPLOAD_FILE_ABORTED) {
    Update.abort();
    updateOk = false;
    otaStop();
  }
}

static void handleRoot() {
  String html = F("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'>"
                  "<body style='font-family:sans-serif;background:#0e0e12;color:#eee;padding:24px'>"
                  "<h2>MBG Som LED</h2><p>Firmware ");
  html += fwVersion();
  html += F("</p><p>Use o app MBG Som LED no celular para controlar.</p></body>");
  server.send(200, "text/html", html);
}

static void setupWeb() {
  server.on("/", HTTP_GET, handleRoot);
  server.on("/api/info", HTTP_GET, handleInfo);
  server.on("/api/state", HTTP_GET, handleGetState);
  server.on("/api/state", HTTP_POST, handlePostState);
  server.on("/api/effects", HTTP_GET, handleEffects);
  server.on("/api/scenes", HTTP_GET, handleGetScenes);
  server.on("/api/scenes", HTTP_POST, handlePostScenes);
  server.on("/api/config", HTTP_GET, handleGetConfig);
  server.on("/api/config", HTTP_POST, handlePostConfig);
  server.on("/api/audio", HTTP_GET, handleAudio);
  server.on("/api/reset", HTTP_POST, handleFactoryReset);
  server.on("/api/update", HTTP_POST, handleUpdateDone, handleUpdateUpload);
  server.onNotFound([]() { server.send(404, "text/plain", "nao encontrado"); });
  server.begin();
}

static void setupWifi() {
  WiFi.persistent(false);
  WiFi.mode(WIFI_AP_STA);
  WiFi.setSleep(false);
  IPAddress ip(4, 3, 2, 1);
  IPAddress mask(255, 255, 255, 0);
  WiFi.softAPConfig(ip, ip, mask);
  const char* pass = strlen(wifiCfg.apPass) >= 8 ? wifiCfg.apPass : NULL;
  WiFi.softAP(wifiCfg.apName, pass);
  if (wifiCfg.staSsid[0]) {
    WiFi.setAutoReconnect(false);   // quem cuida de reconectar é o wifiTick()
    WiFi.begin(wifiCfg.staSsid, wifiCfg.staPass);
    staTrying = true;
    staSince = millis();
  } else {
    WiFi.enableSTA(false);
  }
}

// Wi-Fi de casa: se não achar a rede em 20 s, desliga a busca.
// Procurar a rede de casa faz o ESP32 trocar de canal o tempo todo e a rede MBG-Som-LED
// fica instável (o celular não conecta fora de casa). Tenta de novo a cada 3 min,
// mas só se ninguém estiver conectado na rede do controlador.
static void wifiTick(uint32_t now) {
  if (!wifiCfg.staSsid[0]) return;
  bool up = WiFi.status() == WL_CONNECTED;
  if (up) { staTrying = false; staSince = now; return; }
  if (staTrying) {
    if (now - staSince > 20000) {
      WiFi.disconnect(false, false);
      WiFi.enableSTA(false);
      staTrying = false;
      staSince = now;
    }
  } else if (now - staSince > 180000 && WiFi.softAPgetStationNum() == 0) {
    WiFi.enableSTA(true);
    WiFi.begin(wifiCfg.staSsid, wifiCfg.staPass);
    staTrying = true;
    staSince = now;
  }
}

// ---------------------------------------------------------------- main

void setup() {
  Serial.begin(115200);
  defaults();
  if (!LittleFS.begin(true)) Serial.println("LittleFS falhou");
  loadAll();
  if (hw.relayPin >= 0) pinMode(hw.relayPin, OUTPUT);
  updateRelay();
  setupLeds();
  audioBegin();
  setupWifi();
  setupWeb();
  Serial.printf("MBG Som LED %s pronto\n", fwVersion());
}

void loop() {
  server.handleClient();
  uint32_t now = millis();
  wifiTick(now);
  if (otaActive) {
    // envio interrompido sem aviso: volta ao normal
    if (!rebootAt && now - otaLastData > 20000) { Update.abort(); otaStop(); }
  } else if (now - lastFrame >= 16) {
    lastFrame = now;
    renderFrame();
  }
  if (!otaActive && stateDirty && now - dirtySince > 3000) saveState();
  if (rebootAt && (int32_t)(now - rebootAt) >= 0) ESP.restart();
}
