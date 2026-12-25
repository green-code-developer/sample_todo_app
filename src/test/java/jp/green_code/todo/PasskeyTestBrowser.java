package jp.green_code.todo;

import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.PublicKeyCredentialCreationOptions;
import com.webauthn4j.data.PublicKeyCredentialRequestOptions;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.test.authenticator.webauthn.NoneAttestationAuthenticator;
import com.webauthn4j.test.authenticator.webauthn.WebAuthnAuthenticatorAdaptor;
import com.webauthn4j.test.client.ClientPlatform;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * テスト用のブラウザ。cookie を持ち、webauthn4j-test の認証器でパスキーを作る
 * インスタンスごとに別のブラウザになる
 */
public class PasskeyTestBrowser {

    private static final ObjectConverter CONVERTER = new ObjectConverter();

    private final String baseUrl;
    private final String origin;
    private final CookieManager cookieManager = new CookieManager();
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookieManager).build();

    /**
     * @param origin 認証器の応答に入るオリジン
     */
    public PasskeyTestBrowser(int port, String origin) {
        this.baseUrl = "http://localhost:" + port;
        this.origin = origin;
    }

    /** 認証器。登録のたびに署名カウンターが 1 増える */
    public static NoneAttestationAuthenticator newAuthenticator(AAGUID aaguid) {
        return new NoneAttestationAuthenticator(aaguid);
    }

    public HttpResponse<String> get(String path) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).header("Accept", "text/html").build()).join();
    }

    public CompletableFuture<HttpResponse<String>> postFormAsync(String path, String csrfToken, Map<String, String> form) {
        var body = new StringBuilder("_csrf=" + URLEncoder.encode(csrfToken, UTF_8));
        form.forEach((k, v) -> body.append("&").append(k).append("=").append(URLEncoder.encode(v, UTF_8)));
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept", "text/html")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(body.toString())).build());
    }

    public HttpResponse<String> postForm(String path, Map<String, String> form) {
        return postFormAsync(path, csrfToken(), form).join();
    }

    public CompletableFuture<HttpResponse<String>> postJsonAsync(String path, String csrfToken, String json) {
        return send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("X-CSRF-TOKEN", csrfToken)
                .POST(BodyPublishers.ofString(json)).build());
    }

    public HttpResponse<String> postJson(String path, String json) {
        return postJsonAsync(path, csrfToken(), json).join();
    }

    private CompletableFuture<HttpResponse<String>> send(HttpRequest request) {
        return client.sendAsync(request, BodyHandlers.ofString());
    }

    public String csrfToken() {
        var matcher = Pattern.compile("name=\"app-csrf-token\" content=\"([^\"]+)\"").matcher(get("/passkey").body());
        if (!matcher.find()) {
            throw new IllegalStateException("CSRF トークンが見つからない");
        }
        return matcher.group(1);
    }

    public String sessionId() {
        return cookieManager.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("SESSION")).map(HttpCookie::getValue).findFirst().orElse("");
    }

    /** 登録。サーバーの応答を返す */
    public HttpResponse<String> register(NoneAttestationAuthenticator authenticator, String name) {
        var options = registrationOptions(name);
        var json = createCredential(authenticator, options);
        return postJson("/passkey/guest/registration", json);
    }

    public String registrationOptions(String name) {
        return postJson("/passkey/guest/registration/options", "{\"name\":\"" + name + "\"}").body();
    }

    /** パスキーの追加。サーバーの応答を返す */
    public HttpResponse<String> addPasskey(NoneAttestationAuthenticator authenticator) {
        var options = addOptions();
        var json = createCredential(authenticator, options);
        return postJson("/passkey/member/add", json);
    }

    public String addOptions() {
        return postJson("/passkey/member/add/options", "{}").body();
    }

    /** navigator.credentials.create() と toJSON() の代わり */
    public String createCredential(NoneAttestationAuthenticator authenticator, String optionsJson) {
        var options = CONVERTER.getJsonMapper().readValue(optionsJson, PublicKeyCredentialCreationOptions.class);
        var credential = client(authenticator).create(options);
        var response = credential.getResponse();
        return toJson(credential.getRawId(), Map.of(
                "clientDataJSON", base64url(Objects.requireNonNull(response).getClientDataJSON()),
                "attestationObject", base64url(response.getAttestationObject()),
                "transports", List.of("internal", "hybrid")));
    }

    public HttpResponse<String> login(NoneAttestationAuthenticator authenticator) {
        var options = authenticationOptions();
        var json = getCredential(authenticator, options);
        return postJson("/passkey/guest/authentication", json);
    }

    public String authenticationOptions() {
        return postJson("/passkey/guest/authentication/options", "{}").body();
    }

    /** navigator.credentials.get() と toJSON() の代わり */
    public String getCredential(NoneAttestationAuthenticator authenticator, String optionsJson) {
        return getCredential(authenticator, optionsJson, null);
    }

    /**
     * @param userHandle null でなければ、応答の userHandle をこの値に差し替える
     */
    public String getCredential(NoneAttestationAuthenticator authenticator, String optionsJson, byte[] userHandle) {
        var options = CONVERTER.getJsonMapper().readValue(optionsJson, PublicKeyCredentialRequestOptions.class);
        var credential = client(authenticator).get(options);
        var response = credential.getResponse();
        return toJson(credential.getRawId(), Map.of(
                "clientDataJSON", base64url(Objects.requireNonNull(response).getClientDataJSON()),
                "authenticatorData", base64url(response.getAuthenticatorData()),
                "signature", base64url(response.getSignature()),
                "userHandle", base64url(userHandle == null ? response.getUserHandle() : userHandle)));
    }

    private ClientPlatform client(NoneAttestationAuthenticator authenticator) {
        return new ClientPlatform(new Origin(origin), new WebAuthnAuthenticatorAdaptor(authenticator));
    }

    private static String toJson(byte[] id, Map<String, Object> response) {
        return CONVERTER.getJsonMapper().writeValueAsString(Map.of(
                "id", base64url(id),
                "rawId", base64url(id),
                "type", "public-key",
                "response", response,
                "clientExtensionResults", Map.of()));
    }

    private static String base64url(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
