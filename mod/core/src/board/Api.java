package board;
import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;

final class Api {
  final String base, slug, pin;
  String token = "";
  Api(String link, String pin) {
    URI uri = URI.create(link);
    String path = uri.getPath();
    if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
        || uri.getFragment() != null || !path.matches("/w/[A-Za-z0-9_-]{1,48}/?")
        || !("https".equals(uri.getScheme())
            || ("http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost()))))
      throw new IllegalArgumentException("需要 HTTPS 工作区链接 /w/工作区");
    base = uri.getScheme() + "://" + uri.getRawAuthority();
    slug = path.split("/")[2];
    if (pin.matches("[A-Za-z0-9_-]{43}")) {
      StringBuilder hex = new StringBuilder();
      for (byte b : java.util.Base64.getUrlDecoder().decode(pin))
        hex.append(String.format("%02x", b & 255));
      pin = hex.toString();
    }
    this.pin = pin.replace(":", "").toLowerCase(java.util.Locale.ROOT);
    if (!this.pin.isEmpty() && !this.pin.matches("[0-9a-f]{64}"))
      throw new IllegalArgumentException("SHA256 指纹格式错误");
  }
  String link() {
    return base + "/w/" + slug;
  }
  static JsonObject obj(Object... kv) {
    JsonObject o = new JsonObject();
    for (int i = 0; i < kv.length; i += 2) o.add((String) kv[i], new Gson().toJsonTree(kv[i + 1]));
    return o;
  }
  static String s(JsonObject o, String key) {
    return o == null || !o.has(key) || o.get(key).isJsonNull() ? "" : o.get(key).getAsString();
  }
  static boolean yes(JsonObject o, String key) {
    return "true".equals(s(o, key));
  }
  static JsonObject parse(String raw) {
    return new JsonParser().parse(raw).getAsJsonObject();
  }
  JsonObject call(String path, JsonObject data) throws Exception {
    return parse(new String(request("/api/v1/" + path,
                                new GsonBuilder().serializeNulls().create().toJson(data).getBytes(
                                    StandardCharsets.UTF_8)),
        StandardCharsets.UTF_8));
  }
  // Optional out-of-band pin for a private, self-signed deployment. Keep hostname checks.
  private SSLSocketFactory pinned() throws Exception {
    SSLContext context = SSLContext.getInstance("TLS");
    TrustManager trust = new X509TrustManager() {
      public X509Certificate[] getAcceptedIssuers() {
        return new X509Certificate[0];
      }
      public void checkClientTrusted(X509Certificate[] c, String alg) throws CertificateException {
        throw new CertificateException();
      }
      public void checkServerTrusted(X509Certificate[] c, String alg) throws CertificateException {
        if (c.length == 0)
          throw new CertificateException();
        c[0].checkValidity();
        try {
          StringBuilder hex = new StringBuilder();
          for (byte b : MessageDigest.getInstance("SHA-256").digest(c[0].getEncoded()))
            hex.append(String.format("%02x", b & 255));
          if (!pin.equals(hex.toString()))
            throw new CertificateException("证书指纹不匹配");
        } catch (NoSuchAlgorithmException e) {
          throw new CertificateException(e);
        }
      }
    };
    context.init(null, new TrustManager[] {trust}, null);
    return context.getSocketFactory();
  }
  byte[] request(String path, byte[] body) throws Exception {
    HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
    if (!pin.isEmpty() && c instanceof HttpsURLConnection)
      ((HttpsURLConnection) c).setSSLSocketFactory(pinned());
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(7000);
    c.setReadTimeout(12000);
    c.setRequestProperty("X-BlockBoard", "1");
    if (!token.isEmpty())
      c.setRequestProperty("Authorization", "Bearer " + token);
    try {
      if (body != null) {
        c.setDoOutput(true);
        c.setRequestProperty(
            "Content-Type", path.startsWith("/image/") ? "image/jpeg" : "application/json");
        try (OutputStream out = c.getOutputStream()) {
          out.write(body);
        }
      }
      int status = c.getResponseCode();
      if (status >= 300 && status < 400)
        throw new IOException("禁止重定向");
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      try (InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
        byte[] block = new byte[8192];
        int n;
        while (in != null && (n = in.read(block)) != -1) {
          if (bytes.size() + n > 16777216)
            throw new IOException("响应过大");
          bytes.write(block, 0, n);
        }
      }
      if (status >= 400) {
        String msg = "HTTP " + status;
        try {
          msg += " " + s(parse(bytes.toString("UTF-8")), "error");
        } catch (Exception ignored) {
        }
        throw new IOException(msg);
      }
      return bytes.toByteArray();
    } finally {
      c.disconnect();
    }
  }
}
