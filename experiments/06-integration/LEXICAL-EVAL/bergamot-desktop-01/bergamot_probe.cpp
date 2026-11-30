// Bergamot reference probe for LEXICAL-EVAL prediction contract v3.
//
// This is a thin, read-only driver over the upstream Bergamot C++ API
// (AsyncService / TranslationModel / Response) pinned at
// 9271618ebbdc5d21ac4dc4df9e72beb7ce644774. It does not implement any
// translation or MWE heuristic of its own.
//
// Input (stdin), one request per line:
//   case_id <TAB> span_start_utf8_byte <TAB> span_end_utf8_byte <TAB> base64(sentence)
//
// Output (stdout), one JSON object per line:
//   case_id, translation, source/target tokens, per-sentence soft alignment
//   matrices, and the upstream HTML projection of the requested source span.
//
// The source span is only used to place <em>...</em> around it before the
// upstream HTML projector runs. Translation itself always sees the plain
// sentence. Native target-span selection is done by the Python adapter from
// the preserved raw matrix; this probe does not choose an English span.

#include <sys/resource.h>

#include <chrono>
#include <cstdint>
#include <cstdlib>
#include <exception>
#include <future>
#include <iomanip>
#include <iostream>
#include <limits>
#include <memory>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>

#include "translator/byte_array_util.h"
#include "translator/html.h"
#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"

namespace {

using marian::bergamot::AnnotatedText;
using marian::bergamot::AsyncService;
using marian::bergamot::ByteRange;
using marian::bergamot::HTML;
using marian::bergamot::Response;
using marian::bergamot::ResponseOptions;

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
          out << "\\u" << std::hex << std::setw(4) << std::setfill('0') << static_cast<int>(c)
              << std::dec << std::setfill(' ');
        } else {
          out << static_cast<char>(c);
        }
    }
  }
  return out.str();
}

std::string base64_decode(const std::string &encoded) {
  static const std::string alphabet =
      "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
  std::string out;
  int value = 0;
  int bits = -8;
  for (unsigned char c : encoded) {
    if (c == '=') break;
    const auto pos = alphabet.find(static_cast<char>(c));
    if (pos == std::string::npos) {
      throw std::runtime_error("invalid base64 input");
    }
    value = (value << 6) + static_cast<int>(pos);
    bits += 6;
    if (bits >= 0) {
      out.push_back(static_cast<char>((value >> bits) & 0xFF));
      bits -= 8;
    }
  }
  return out;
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
      out << "{\"sentence\":" << sentence << ",\"word\":" << word << ",\"begin\":" << range.begin
          << ",\"end\":" << range.end << ",\"surface\":\"" << json_escape(std::string_view(view.data(), view.size()))
          << "\"}";
    }
  }
  out << "]";
}

void write_sentences(std::ostream &out, const AnnotatedText &text) {
  out << "[";
  for (size_t sentence = 0; sentence < text.numSentences(); ++sentence) {
    if (sentence) out << ",";
    const auto view = text.sentence(sentence);
    out << "{\"index\":" << sentence << ",\"text\":\""
        << json_escape(std::string_view(view.data(), view.size())) << "\"}";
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

struct ProbeRequest {
  std::string case_id;
  size_t span_begin = 0;
  size_t span_end = 0;
  std::string sentence;
};

ProbeRequest parse_request(const std::string &line) {
  const auto first = line.find('\t');
  const auto second = line.find('\t', first + 1);
  const auto third = line.find('\t', second + 1);
  if (first == std::string::npos || second == std::string::npos || third == std::string::npos) {
    throw std::runtime_error("request must have four tab-separated fields");
  }
  ProbeRequest request;
  request.case_id = line.substr(0, first);
  request.span_begin = static_cast<size_t>(std::stoull(line.substr(first + 1, second - first - 1)));
  request.span_end = static_cast<size_t>(std::stoull(line.substr(second + 1, third - second - 1)));
  request.sentence = base64_decode(line.substr(third + 1));
  if (request.span_end < request.span_begin || request.span_end > request.sentence.size()) {
    throw std::runtime_error("source span is outside the sentence bytes");
  }
  return request;
}

Response translate(AsyncService &service, const std::shared_ptr<marian::bergamot::TranslationModel> &model,
                   std::string sentence) {
  ResponseOptions options;
  options.alignment = true;
  options.HTML = false;
  options.qualityScores = false;

  std::promise<Response> promise;
  std::future<Response> future = promise.get_future();
  auto callback = [&promise](Response &&response) { promise.set_value(std::move(response)); };
  service.translate(model, std::move(sentence), callback, options);
  return future.get();
}

std::string make_marked_source(const ProbeRequest &request) {
  std::string marked = request.sentence;
  marked.insert(request.span_end, "</em>");
  marked.insert(request.span_begin, "<em>");
  return marked;
}

void run_case(AsyncService &service, const std::shared_ptr<marian::bergamot::TranslationModel> &model,
              const ProbeRequest &request) {
  const auto start = std::chrono::steady_clock::now();
  Response response;
  std::string translation_error;
  try {
    response = translate(service, model, request.sentence);
  } catch (const std::exception &error) {
    translation_error = error.what();
  }
  const auto after_translation = std::chrono::steady_clock::now();

  std::string html_projection;
  std::string html_error;
  std::string html_source;
  bool html_source_matches = false;
  if (translation_error.empty()) {
    try {
      std::string marked = make_marked_source(request);
      HTML::Options html_options;
      html_options.substituteInlineTagsWithSpaces = false;
      HTML html(std::move(marked), true, std::move(html_options));
      // The HTML constructor rewrites its rvalue argument to the plain text it
      // parsed. That text is the actual input to the translation model.
      html_source = marked;
      html_source_matches = (html_source == request.sentence);
      Response projected = response;
      html.restore(projected);
      html_projection = projected.target.text;
    } catch (const std::exception &error) {
      html_error = error.what();
    }
  }
  const auto end = std::chrono::steady_clock::now();

  const auto translate_ms =
      std::chrono::duration<double, std::milli>(after_translation - start).count();
  const auto total_ms = std::chrono::duration<double, std::milli>(end - start).count();

  std::cout << "{";
  std::cout << "\"case_id\":\"" << json_escape(request.case_id) << "\"";
  if (!translation_error.empty()) {
    std::cout << ",\"error\":\"" << json_escape(translation_error) << "\"";
  }
  std::cout << ",\"translation\":";
  if (translation_error.empty()) {
    std::cout << "\"" << json_escape(response.target.text) << "\"";
  } else {
    std::cout << "null";
  }
  std::cout << ",\"source_text\":";
  if (translation_error.empty()) {
    std::cout << "\"" << json_escape(response.source.text) << "\"";
  } else {
    std::cout << "null";
  }
  std::cout << ",\"source_sentences\":";
  if (translation_error.empty()) {
    write_sentences(std::cout, response.source);
  } else {
    std::cout << "[]";
  }
  std::cout << ",\"target_sentences\":";
  if (translation_error.empty()) {
    write_sentences(std::cout, response.target);
  } else {
    std::cout << "[]";
  }
  std::cout << ",\"source_tokens\":";
  if (translation_error.empty()) {
    write_tokens(std::cout, response.source);
  } else {
    std::cout << "[]";
  }
  std::cout << ",\"target_tokens\":";
  if (translation_error.empty()) {
    write_tokens(std::cout, response.target);
  } else {
    std::cout << "[]";
  }
  std::cout << ",\"alignments\":";
  if (translation_error.empty()) {
    write_alignments(std::cout, response);
  } else {
    std::cout << "[]";
  }
  std::cout << ",\"html_projection\":";
  if (!html_projection.empty()) {
    std::cout << "\"" << json_escape(html_projection) << "\"";
  } else {
    std::cout << "null";
  }
  std::cout << ",\"html_error\":";
  if (!html_error.empty()) {
    std::cout << "\"" << json_escape(html_error) << "\"";
  } else {
    std::cout << "null";
  }
  std::cout << ",\"html_source_matches\":" << (html_source_matches ? "true" : "false");
  std::cout << ",\"translate_ms\":" << std::fixed << std::setprecision(3) << translate_ms;
  std::cout << ",\"total_ms\":" << std::fixed << std::setprecision(3) << total_ms;
  std::cout << "}" << std::endl;
}

}  // namespace

int main(int argc, char *argv[]) {
  using namespace marian::bergamot;

  ConfigParser<AsyncService> config_parser("Bergamot lexical-eval probe", /*multiOpMode=*/false);
  config_parser.parseArgs(argc, argv);
  const auto &config = config_parser.getConfig();
  if (config.modelConfigPaths.empty()) {
    std::cerr << "a model config path is required" << std::endl;
    return 2;
  }

  AsyncService service(config.serviceConfig);
  const auto load_start = std::chrono::steady_clock::now();
  auto options = parseOptionsFromFilePath(config.modelConfigPaths.front());
  auto model = service.createCompatibleModel(options);
  const auto load_ms =
      std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - load_start).count();
  std::cerr << "MODEL_LOAD_MS=" << std::fixed << std::setprecision(3) << load_ms << std::endl;

  std::string line;
  while (std::getline(std::cin, line)) {
    if (line.empty()) continue;
    try {
      const ProbeRequest request = parse_request(line);
      run_case(service, model, request);
    } catch (const std::exception &error) {
      std::cout << "{\"case_id\":\"\",\"error\":\"" << json_escape(error.what())
                << "\",\"translation\":null}" << std::endl;
    }
  }

  struct rusage usage {};
  if (getrusage(RUSAGE_SELF, &usage) == 0) {
#ifdef __APPLE__
    const long long peak_rss_kb = static_cast<long long>(usage.ru_maxrss) / 1024;
#else
    const long long peak_rss_kb = static_cast<long long>(usage.ru_maxrss);
#endif
    std::cerr << "PEAK_RSS_KB=" << peak_rss_kb << std::endl;
  }
  return 0;
}
