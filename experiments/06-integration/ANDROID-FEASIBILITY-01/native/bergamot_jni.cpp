// JNI bridge over the upstream Bergamot C++ API pinned at
// 9271618ebbdc5d21ac4dc4df9e72beb7ce644774.
//
// This is a thin, read-only driver. It does not implement translation,
// tokenization or alignment logic of its own. The JSON fields mirror the
// accepted desktop probe (bergamot_probe.cpp), minus the HTML projection that
// the diagnostic app does not consume.
//
// Error handling returns a JSON object with an `error` field; no exception is
// allowed to cross the JNI boundary.

#include <jni.h>

#include <sys/resource.h>

#include <chrono>
#include <cstdint>
#include <exception>
#include <future>
#include <iomanip>
#include <memory>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>

#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"

namespace {

using marian::bergamot::AnnotatedText;
using marian::bergamot::AsyncService;
using marian::bergamot::ByteRange;
using marian::bergamot::Response;
using marian::bergamot::ResponseOptions;

struct Runtime {
  AsyncService::Config serviceConfig;
  std::unique_ptr<AsyncService> service;
  std::shared_ptr<marian::bergamot::TranslationModel> model;
  double modelLoadMs = 0.0;
  long long peakRssKbAtLoad = 0;
};

Runtime *g_runtime = nullptr;

std::string json_escape(std::string_view input) {
  std::ostringstream out;
  for (unsigned char c : input) {
    switch (c) {
      case '"':
        out << "\\\"";
        break;
      case '\\':
        out << "\\\\";
        break;
      case '\b':
        out << "\\b";
        break;
      case '\f':
        out << "\\f";
        break;
      case '\n':
        out << "\\n";
        break;
      case '\r':
        out << "\\r";
        break;
      case '\t':
        out << "\\t";
        break;
      default:
        if (c < 0x20) {
          out << "\\u" << std::hex << std::setw(4) << std::setfill('0')
              << static_cast<int>(c) << std::dec << std::setfill(' ');
        } else {
          out << static_cast<char>(c);
        }
    }
  }
  return out.str();
}

long long peak_rss_kb() {
  struct rusage usage {};
  if (getrusage(RUSAGE_SELF, &usage) != 0) return -1;
#if defined(__APPLE__)
  return static_cast<long long>(usage.ru_maxrss) / 1024;
#else
  return static_cast<long long>(usage.ru_maxrss);
#endif
}

void write_tokens(std::ostream &out, const AnnotatedText &text) {
  out << "[";
  bool first = true;
  for (size_t sentence = 0; sentence < text.numSentences(); ++sentence) {
    for (size_t word = 0; word < text.numWords(sentence); ++word) {
      const ByteRange range = text.wordAsByteRange(sentence, word);
      const auto view = text.word(sentence, word);
      if (!first) out << ",";
      first = false;
      out << "{\"sentence\":" << sentence << ",\"word\":" << word
          << ",\"begin\":" << range.begin << ",\"end\":" << range.end
          << ",\"surface\":\"" << json_escape(std::string_view(view.data(), view.size()))
          << "\"}";
    }
  }
  out << "]";
}

void write_alignments(std::ostream &out, const Response &response) {
  out << "[";
  for (size_t sentence = 0; sentence < response.alignments.size(); ++sentence) {
    if (sentence) out << ",";
    out << "[";
    const auto &matrix = response.alignments[sentence];
    for (size_t target = 0; target < matrix.size(); ++target) {
      if (target) out << ",";
      out << "[";
      for (size_t source = 0; source < matrix[target].size(); ++source) {
        if (source) out << ",";
        out << static_cast<double>(matrix[target][source]);
      }
      out << "]";
    }
    out << "]";
  }
  out << "]";
}

std::string translate_to_json(const std::string &sentence) {
  if (g_runtime == nullptr || g_runtime->service == nullptr || g_runtime->model == nullptr) {
    return "{\"error\":\"model is not initialized\"}";
  }

  ResponseOptions options;
  options.alignment = true;
  options.HTML = false;
  options.qualityScores = false;

  const auto start = std::chrono::steady_clock::now();
  Response response;
  std::string error;
  try {
    std::promise<Response> promise;
    std::future<Response> future = promise.get_future();
    auto callback = [&promise](Response &&value) { promise.set_value(std::move(value)); };
    g_runtime->service->translate(g_runtime->model, std::string(sentence), callback, options);
    response = future.get();
  } catch (const std::exception &exception) {
    error = exception.what();
  }
  const auto end = std::chrono::steady_clock::now();
  const double total_ms = std::chrono::duration<double, std::milli>(end - start).count();

  std::ostringstream out;
  out << "{";
  if (!error.empty()) {
    out << "\"error\":\"" << json_escape(error) << "\",\"translation\":null";
  } else {
    out << "\"translation\":\"" << json_escape(response.target.text) << "\"";
    out << ",\"source_text\":\"" << json_escape(response.source.text) << "\"";
    out << ",\"source_tokens\":";
    write_tokens(out, response.source);
    out << ",\"target_tokens\":";
    write_tokens(out, response.target);
    out << ",\"alignments\":";
    write_alignments(out, response);
  }
  out << ",\"native_total_ms\":" << std::fixed << std::setprecision(3) << total_ms;
  out << "}";
  return out.str();
}

std::string init_model(const std::string &config_path) {
  if (g_runtime != nullptr) {
    return "{\"error\":\"a model is already loaded\"}";
  }
  auto runtime = std::make_unique<Runtime>();
  const auto start = std::chrono::steady_clock::now();
  try {
    // Defaults are identical to the accepted desktop probe: one worker and a
    // disabled translation cache. The config file is the frozen model config.
    runtime->service = std::make_unique<AsyncService>(runtime->serviceConfig);
    auto options = marian::bergamot::parseOptionsFromFilePath(config_path);
    runtime->model = runtime->service->createCompatibleModel(options);
  } catch (const std::exception &exception) {
    return std::string("{\"error\":\"") + json_escape(exception.what()) + "\"}";
  }
  runtime->modelLoadMs =
      std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - start).count();
  runtime->peakRssKbAtLoad = peak_rss_kb();
  g_runtime = runtime.release();

  std::ostringstream out;
  out << "{\"status\":\"OK\",\"model_load_ms\":" << std::fixed << std::setprecision(3)
      << g_runtime->modelLoadMs << ",\"peak_rss_kb_at_load\":" << g_runtime->peakRssKbAtLoad
      << "}";
  return out.str();
}

void close_model() {
  if (g_runtime == nullptr) return;
  if (g_runtime->service != nullptr) {
    try {
      g_runtime->service->clear();
    } catch (...) {
    }
  }
  delete g_runtime;
  g_runtime = nullptr;
}

std::string jstring_to_utf8(JNIEnv *env, jstring value) {
  if (value == nullptr) return {};
  const char *chars = env->GetStringUTFChars(value, nullptr);
  if (chars == nullptr) throw std::runtime_error("GetStringUTFChars failed");
  std::string result(chars);
  env->ReleaseStringUTFChars(value, chars);
  return result;
}

jstring utf8_to_jstring(JNIEnv *env, const std::string &value) {
  return env->NewStringUTF(value.c_str());
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_net_awkay_spanishreader_diagnostic_NativeBergamot_nativeInit(JNIEnv *env, jobject,
                                                                  jstring configPath) {
  try {
    return utf8_to_jstring(env, init_model(jstring_to_utf8(env, configPath)));
  } catch (const std::exception &exception) {
    return utf8_to_jstring(env, std::string("{\"error\":\"") + json_escape(exception.what()) + "\"}");
  }
}

extern "C" JNIEXPORT jstring JNICALL
Java_net_awkay_spanishreader_diagnostic_NativeBergamot_nativeTranslate(JNIEnv *env, jobject,
                                                                       jstring sentence) {
  try {
    return utf8_to_jstring(env, translate_to_json(jstring_to_utf8(env, sentence)));
  } catch (const std::exception &exception) {
    return utf8_to_jstring(env, std::string("{\"error\":\"") + json_escape(exception.what()) + "\"}");
  }
}

extern "C" JNIEXPORT jstring JNICALL
Java_net_awkay_spanishreader_diagnostic_NativeBergamot_nativeModelInfo(JNIEnv *env, jobject) {
  if (g_runtime == nullptr) {
    return utf8_to_jstring(env, "{\"loaded\":false}");
  }
  std::ostringstream out;
  out << "{\"loaded\":true,\"model_load_ms\":" << std::fixed << std::setprecision(3)
      << g_runtime->modelLoadMs << ",\"peak_rss_kb_at_load\":" << g_runtime->peakRssKbAtLoad
      << ",\"peak_rss_kb_current\":" << peak_rss_kb() << "}";
  return utf8_to_jstring(env, out.str());
}

extern "C" JNIEXPORT void JNICALL
Java_net_awkay_spanishreader_diagnostic_NativeBergamot_nativeClose(JNIEnv *, jobject) {
  close_model();
}

extern "C" JNIEXPORT jstring JNICALL
Java_net_awkay_spanishreader_diagnostic_NativeBergamot_nativeBuildInfo(JNIEnv *env, jobject) {
  return utf8_to_jstring(env,
                         "{\"upstream_commit\":\"9271618ebbdc5d21ac4dc4df9e72beb7ce644774\","
                         "\"probe_contract\":\"v3-native\"}");
}
