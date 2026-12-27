package jp.green_code.todo;

import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.test.authenticator.webauthn.NoneAttestationAuthenticator;
import com.webauthn4j.test.authenticator.webauthn.exception.InvalidStateException;
import jp.green_code.todo.domain.config.AppProperties;
import jp.green_code.todo.domain.service.PasskeyAccountService;
import jp.green_code.todo.domain.service.PasskeyNicknameSuggester;
import jp.green_code.todo.domain.task.PasskeyCleanupTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static jp.green_code.todo.PasskeyTestBrowser.newAuthenticator;
import static jp.green_code.todo.domain.service.PasskeyChallengeService.USER_NAME_PREFIX;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * パスキー認証の動作のうち、実機が要るもの以外を確かめる
 * 見出しの番号は docs/specs/0001-パスキー認証/spec-0001-1-要件.md の「やりたいこと」に対応する
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
public class TestPasskey {

    private static final String APPLE = "fbfc3007-154e-4ecc-8c0b-6e020557d7bd";
    private static final String UNKNOWN = "11111111-2222-3333-4444-555555555555";
    private static final String REGISTRATION_FAILED = "パスキーを登録できませんでした";
    private static final String LOGIN_FAILED = "ログインできませんでした";
    private static final String LOGIN_NOT_REGISTERED = "このパスキーは、サーバーから削除されています。もう一度登録してください。";

    @LocalServerPort
    private int port;
    @Autowired
    private AppProperties appProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PasskeyAccountService passkeyAccountService;
    @Autowired
    private PasskeyCleanupTask passkeyCleanupTask;

    // テストで作ったアカウントだけを消せるように、名前の先頭を揃える
    private final String name = "t-" + UUID.randomUUID().toString().substring(0, 18);
    private PasskeyTestBrowser browser;
    private NoneAttestationAuthenticator authenticator;

    @BeforeEach
    void before() {
        browser = newBrowser();
        authenticator = newAuthenticator(new AAGUID(APPLE));
    }

    @AfterEach
    void after() {
        jdbcTemplate.update("delete from passkey_account where name like ?", name + "%");
        jdbcTemplate.update("delete from todo where detail = ?", name);
    }

    private PasskeyTestBrowser newBrowser() {
        return new PasskeyTestBrowser(port, appProperties.url());
    }

    // ---- 1-1 todo は今まで通り

    @Test
    @DisplayName("未ログインで todo の画面と登録が使える")
    void todoWithoutLogin() {
        assertEquals(200, browser.get("/list").statusCode());
        assertEquals(200, browser.get("/new").statusCode());
        assertEquals(302, browser.postForm("/upsert", Map.of("detail", name)).statusCode());
        var todoId = jdbcTemplate.queryForObject("select todo_id from todo where detail = ?", Long.class, name);
        assertEquals(200, browser.get("/edit/" + todoId).statusCode());
    }

    @Test
    @DisplayName("todo のサイドメニューに増えるのは「パスキー」の 1 つだけ")
    void todoSideMenu() {
        var body = browser.get("/list").body();
        // 広い画面用と狭い画面用で 2 回出る
        assertEquals(2 * 3, count(body, "data-side-key="));
        assertEquals(2, count(body, "href=\"/passkey\""));
    }

    // ---- 1-2 todo と混ぜない

    @Test
    @DisplayName("登録、todo の更新、自動削除で、todo のアカウントと行は変わらない")
    void separatedFromTodo() {
        var accounts = countRows("account");
        signUp(browser, authenticator);
        assertEquals(accounts, countRows("account"));

        browser.postForm("/upsert", Map.of("detail", name));
        var todo = jdbcTemplate.queryForMap("select * from todo where detail = ?", name);
        browser.postForm("/upsert", Map.of("todoId", todo.get("todo_id").toString(), "detail", name, "todoStatus", "DONE"));
        todo = jdbcTemplate.queryForMap("select * from todo where detail = ?", name);
        assertEquals("DONE", todo.get("todo_status").toString());
        assertEquals(-1L, todo.get("created_by"));
        assertEquals(-1L, todo.get("updated_by"));

        var todos = countRows("todo");
        passkeyCleanupTask.cleanup();
        assertEquals(accounts, countRows("account"));
        assertEquals(todos, countRows("todo"));
    }

    // ---- 2-1 パソコンで認証する

    @Test
    @DisplayName("登録してログインできる")
    void signUpAndLogin() {
        var response = browser.register(authenticator, name);
        assertEquals(200, response.statusCode());
        assertEquals("{\"redirectUrl\":\"/passkey\"}", response.body());
        assertTrue(browser.get("/passkey").body().contains("アカウントを登録しました"));
        assertEquals(1, countAccounts());
        assertEquals(1, credentials().size());

        logout(browser);
        assertEquals(200, browser.login(authenticator).statusCode());
        assertTrue(browser.get("/passkey").body().contains("ログインしました"));
    }

    @Test
    @DisplayName("登録と追加で、ニックネームと AAGUID がログに 1 行で出る")
    @ExtendWith(OutputCaptureExtension.class)
    void registrationLog(CapturedOutput output) {
        signUp(browser, authenticator);
        browser.addPasskey(newAuthenticator(new AAGUID(UNKNOWN)));
        var format = "| END %s passkeyAccountId=" + accountId() + ",name=" + name + ",aaguid=%s ";
        assertTrue(output.getOut().contains(format.formatted("signUp", APPLE)));
        assertTrue(output.getOut().contains(format.formatted("addCredential", UNKNOWN)));

        // 改行を含む名前でも 1 行に収まる
        assertEquals(200, newBrowser().register(newAuthenticator(AAGUID.ZERO), name + "\\nEND").statusCode());
        assertTrue(output.getOut().contains(",name=" + name + " END,aaguid="));
    }

    @Test
    @DisplayName("検証に失敗した応答に改行が入っていても、ログは 1 行に収まる")
    @ExtendWith(OutputCaptureExtension.class)
    void failureLog(CapturedOutput output) {
        var options = browser.registrationOptions(name);
        var json = browser.createCredential(authenticator, options);
        // オリジンは送る側が自由に決められる
        var clientData = "{\"type\":\"webauthn.create\",\"challenge\":\"AAAA\",\"origin\":\"x\\nEND " + name + "\"}";
        var encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(clientData.getBytes(UTF_8));
        var fakeJson = json.replaceAll("\"clientDataJSON\":\"[^\"]+\"", "\"clientDataJSON\":\"" + encoded + "\"");
        assertFailed(REGISTRATION_FAILED, browser.postJson("/passkey/guest/registration", fakeJson));
        assertTrue(output.getOut().contains("x END " + name));
        assertFalse(output.getOut().contains("\nEND " + name));
    }

    @Test
    @DisplayName("同じチャレンジの 2 回目は失敗する")
    void challengeCannotBeReused() {
        signUp(browser, authenticator);
        logout(browser);
        var options = browser.authenticationOptions();
        var valid = browser.getCredential(authenticator, options);
        var challenges = countRows("passkey_challenge");
        // 失敗した検証でもチャレンジは使い終わる。取り出しは検証と別のトランザクションで確定するので、DB からも消える
        var wrongUserHandle = new byte[32];
        var invalid = browser.getCredential(authenticator, options, wrongUserHandle);
        assertFailed(LOGIN_FAILED, browser.postJson("/passkey/guest/authentication", invalid));
        assertEquals(challenges - 1, countRows("passkey_challenge"));
        assertFailed(LOGIN_FAILED, browser.postJson("/passkey/guest/authentication", valid));
    }

    @Test
    @DisplayName("同じチャレンジを同時に送っても、成功するのは 1 つだけ")
    void challengeIsUsedOnceEvenIfSentAtTheSameTime() throws Exception {
        signUp(browser, authenticator);
        logout(browser);
        for (int i = 0; i < 5; i++) {
            var otherBrowser = newBrowser();
            var options = otherBrowser.authenticationOptions();
            var csrfToken = otherBrowser.csrfToken();
            // 署名カウンターの検査で落ちないように、どちらを先に処理しても通る値にしておく
            jdbcTemplate.update("update passkey_credential set sign_count = 0 where passkey_account_id = ?", accountId());
            var json1 = otherBrowser.getCredential(authenticator, options);
            var json2 = otherBrowser.getCredential(authenticator, options);
            var statuses = atTheSameTime(
                    () -> otherBrowser.postJsonAsync("/passkey/guest/authentication", csrfToken, json1).join().statusCode(),
                    () -> otherBrowser.postJsonAsync("/passkey/guest/authentication", csrfToken, json2).join().statusCode());
            assertEquals(1, statuses.stream().filter(s -> s == 200).count(), statuses.toString());
        }
    }

    @Test
    @DisplayName("期限を過ぎたチャレンジでは登録できない")
    void expiredChallenge() {
        var options = browser.registrationOptions(name);
        var json = browser.createCredential(authenticator, options);
        jdbcTemplate.update("update passkey_challenge set expires_at = now() - interval '1 second' where passkey_challenge_id = (select max(passkey_challenge_id) from passkey_challenge)");
        assertFailed(REGISTRATION_FAILED, browser.postJson("/passkey/guest/registration", json));
        assertEquals(0, countAccounts());
    }

    @Test
    @DisplayName("オリジンが違う登録は失敗する")
    void wrongOrigin() {
        var fakeBrowser = new PasskeyTestBrowser(port, "https://example.com");
        assertFailed(REGISTRATION_FAILED, fakeBrowser.register(authenticator, name));
        assertEquals(0, countAccounts());
    }

    @Test
    @DisplayName("RP ID が違う登録は失敗する")
    void wrongRpId() {
        var options = browser.registrationOptions(name);
        var rp = "\"rp\":{\"id\":\"" + appProperties.domain() + "\"";
        assertTrue(options.contains(rp));
        var wrongRpOptions = options.replace(rp, "\"rp\":{\"id\":\"example.com\"");
        var json = browser.createCredential(authenticator, wrongRpOptions);
        assertFailed(REGISTRATION_FAILED, browser.postJson("/passkey/guest/registration", json));
        assertEquals(0, countAccounts());
    }

    @Test
    @DisplayName("本人確認（UV）のないログインは失敗する")
    void withoutUserVerification() {
        signUp(browser, authenticator);
        logout(browser);
        var options = browser.authenticationOptions();
        var discouragedOptions = options.replace("\"userVerification\":\"required\"", "\"userVerification\":\"discouraged\"");
        var json = browser.getCredential(authenticator, discouragedOptions);
        assertFailed(LOGIN_FAILED, browser.postJson("/passkey/guest/authentication", json));
    }

    @Test
    @DisplayName("別のアカウントの userHandle や、削除されたパスキーではログインできない")
    void unknownCredentialAndWrongUserHandle() {
        signUp(browser, authenticator);
        var otherBrowser = newBrowser();
        var otherAuthenticator = newAuthenticator(AAGUID.ZERO);
        assertEquals(200, otherBrowser.register(otherAuthenticator, name + "-2").statusCode());
        logout(browser);

        // 別のアカウントの userHandle
        var otherUserHandle = jdbcTemplate.queryForObject("select user_handle from passkey_account where name = ?", byte[].class, name + "-2");
        var options = browser.authenticationOptions();
        var json = browser.getCredential(authenticator, options, otherUserHandle);
        assertFailed(LOGIN_FAILED, browser.postJson("/passkey/guest/authentication", json));

        // 未登録の credential_id
        jdbcTemplate.update("delete from passkey_account where name = ?", name);
        assertFailed(LOGIN_NOT_REGISTERED, browser.login(authenticator));
    }

    @Test
    @DisplayName("署名カウンターが保存した値以下なら、ログインに失敗する")
    void signCount() {
        signUp(browser, authenticator);
        logout(browser);
        // 認証器のカウンターは登録で 1 になっている
        jdbcTemplate.update("update passkey_credential set sign_count = 5 where passkey_account_id = ?", accountId());
        for (int presented = 2; presented <= 5; presented++) {
            assertFailed(LOGIN_FAILED, browser.login(authenticator));
        }
        assertEquals(200, browser.login(authenticator).statusCode());
        assertEquals(6L, credentials().getFirst().get("sign_count"));
    }

    @Test
    @DisplayName("署名カウンターが常に 0 の認証器でもログインできる")
    void signCountIsAlwaysZero() {
        authenticator.setCountUpEnabled(false);
        signUp(browser, authenticator);
        logout(browser);
        assertEquals(0L, credentials().getFirst().get("sign_count"));
        assertEquals(200, browser.login(authenticator).statusCode());
        assertEquals(0L, credentials().getFirst().get("sign_count"));
    }

    @Test
    @DisplayName("壊れた応答は 400 になり、何も登録されない")
    void brokenResponse() {
        for (var json : List.of("", "{}", "[]", "abc", "{\"id\":\"AA\",\"rawId\":\"AA\",\"type\":\"public-key\",\"response\":{}}")) {
            browser.registrationOptions(name);
            assertEquals(400, browser.postJson("/passkey/guest/registration", json).statusCode(), json);
            browser.authenticationOptions();
            assertEquals(400, browser.postJson("/passkey/guest/authentication", json).statusCode(), json);
        }
        assertEquals(0, countAccounts());
    }

    // ---- 2-3 セッションの作り方を試す

    @Test
    @DisplayName("登録とログインでセッションを作り直す")
    void sessionIsRecreatedOnLogin() {
        browser.get("/passkey");
        var beforeSignUp = browser.sessionId();
        signUp(browser, authenticator);
        var signedUp = browser.sessionId();
        assertNotEquals(beforeSignUp, signedUp);

        logout(browser);
        assertLoggedIn(false, browser);

        var options = browser.authenticationOptions();
        var beforeLogin = browser.sessionId();
        var json = browser.getCredential(authenticator, options);
        var response = browser.postJson("/passkey/guest/authentication", json);
        assertEquals(200, response.statusCode());
        assertFalse(browser.sessionId().isEmpty());
        assertNotEquals(beforeLogin, browser.sessionId());
        assertLoggedIn(true, browser);
    }

    @Test
    @DisplayName("同じブラウザから同時に届いても、どちらも成功する")
    void requestsAtTheSameTime() throws Exception {
        for (int i = 0; i < 5; i++) {
            // どちらのリクエストも、セッションにまだない値を保存する
            var otherBrowser = newBrowser();
            var csrfToken = otherBrowser.csrfToken();
            Callable<Integer> options = () -> otherBrowser.postJsonAsync("/passkey/guest/authentication/options", csrfToken, "{}").join().statusCode();
            assertEquals(List.of(200, 200), atTheSameTime(options, options));
            Callable<Integer> todoList = () -> otherBrowser.get("/list").statusCode();
            assertEquals(List.of(200, 200), atTheSameTime(todoList, todoList));
        }
    }

    // ---- 2-4 テーブル設計を試す

    @Test
    @DisplayName("登録を途中でやめても、アカウントはできない")
    void canceledRegistration() {
        browser.registrationOptions(name);
        assertEquals(0, countAccounts());
    }

    @Test
    @DisplayName("自動削除で、期限を過ぎたチャレンジだけが消える")
    void expiredChallengesAreDeletedByCleanup() {
        browser.registrationOptions(name);
        var id = jdbcTemplate.queryForObject("select max(passkey_challenge_id) from passkey_challenge", Long.class);
        passkeyCleanupTask.cleanup();
        assertEquals(1, jdbcTemplate.queryForObject("select count(*) from passkey_challenge where passkey_challenge_id = ?", Long.class, id));
        jdbcTemplate.update("update passkey_challenge set expires_at = now() - interval '1 second' where passkey_challenge_id = ?", id);
        passkeyCleanupTask.cleanup();
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from passkey_challenge where passkey_challenge_id = ?", Long.class, id));
    }

    @Test
    @DisplayName("ログインすると、行を増やさずに更新する")
    void loginUpdatesTheSameRow() {
        signUp(browser, authenticator);
        logout(browser);
        // 認証器は BS を false で送ってくるので、true にしておいて変わることを見る
        jdbcTemplate.update("update passkey_credential set backup_state = true where passkey_account_id = ?", accountId());
        setLastLoginAt("3 days");
        var before = lastLoginAt();

        assertEquals(200, browser.login(authenticator).statusCode());
        assertEquals(1, credentials().size());
        var credential = credentials().getFirst();
        assertEquals(2L, credential.get("sign_count"));
        assertEquals(false, credential.get("backup_state"));
        assertNotNull(credential.get("last_used_at"));
        assertTrue(before.isBefore(lastLoginAt()));
    }

    // ---- 2-5 複数の端末でログインする

    @Test
    @DisplayName("パスキーを追加すると、どちらでも同じアカウントにログインできる")
    void addPasskey() {
        signUp(browser, authenticator);
        setLastLoginAt("3 days");
        var before = lastLoginAt();
        var sessionId = browser.sessionId();

        var phone = newAuthenticator(new AAGUID(UNKNOWN));
        assertEquals(200, browser.addPasskey(phone).statusCode());
        assertTrue(browser.get("/passkey").body().contains("パスキーを追加しました"));
        assertEquals(1, countAccounts());
        assertEquals(2, credentials().size());
        assertEquals(before, lastLoginAt());
        assertEquals(sessionId, browser.sessionId());

        // どちらのパスキーでも同じアカウントにログインできる
        for (var each : List.of(authenticator, phone)) {
            var otherBrowser = newBrowser();
            assertEquals(200, otherBrowser.login(each).statusCode());
            assertTrue(otherBrowser.get("/passkey").body().contains("app-passkey-name\">" + name + "</strong> さん！"));
        }
    }

    @Test
    @DisplayName("ログインの状態が違う呼び出しは 403 になり、DB に何も書かない")
    void differentLoginState() {
        var challenges = countRows("passkey_challenge");
        // 未ログインで追加を呼ぶ
        for (var path : List.of("/passkey/member/add/options", "/passkey/member/add")) {
            assertEquals(403, browser.postJson(path, "{}").statusCode(), path);
        }
        // これから足す URL も、置き場所だけで決まる。同じ URL が、ログインの状態によって 403 と 404 に分かれる
        assertEquals(403, browser.get("/passkey/member/not-yet").statusCode());
        assertEquals(404, browser.get("/passkey/guest/not-yet").statusCode());

        // ログイン中に登録とログインを呼ぶ
        signUp(browser, authenticator);
        for (var path : List.of("/passkey/guest/registration/options", "/passkey/guest/registration", "/passkey/guest/authentication/options", "/passkey/guest/authentication")) {
            assertEquals(403, browser.postJson(path, "{\"name\":\"" + name + "\"}").statusCode(), path);
        }
        assertEquals(403, browser.get("/passkey/guest/not-yet").statusCode());
        assertEquals(404, browser.get("/passkey/member/not-yet").statusCode());
        assertEquals(challenges, countRows("passkey_challenge"));
        assertEquals(1, countAccounts());
        assertEquals(1, credentials().size());
        assertLoggedIn(true, browser);

        // 画面を開いたまま、アカウントが消えた
        var csrfToken = browser.csrfToken();
        jdbcTemplate.update("delete from passkey_account where name = ?", name);
        assertEquals(403, browser.postJsonAsync("/passkey/member/add/options", csrfToken, "{}").join().statusCode());
        assertEquals(challenges, countRows("passkey_challenge"));
    }

    @Test
    @DisplayName("追加のオプションの excludeCredentials に、登録済みのパスキーが認証器に分かる形で入る")
    void sameAuthenticatorIsExcluded() {
        signUp(browser, authenticator);
        var options = browser.addOptions();
        assertTrue(options.contains("\"transports\":[\"hybrid\",\"internal\"]"), options);
        assertThrows(InvalidStateException.class, () -> browser.createCredential(authenticator, options));
    }

    @Test
    @DisplayName("1 件ずつ削除でき、最後の 1 件は削除できない")
    void deleteOne() {
        signUp(browser, authenticator);
        browser.addPasskey(newAuthenticator(AAGUID.ZERO));
        assertEquals(2, count(browser.get("/passkey").body(), "action=\"/passkey/member/delete\""));

        var ids = credentialIds();
        assertRedirect("/passkey", browser.postForm("/passkey/member/delete", Map.of("passkeyCredentialId", ids.getFirst().toString())));
        var index = browser.get("/passkey");
        assertEquals(200, index.statusCode());
        assertTrue(index.body().contains("パスキーを削除しました"));
        assertEquals(List.of(ids.getLast()), credentialIds());

        // 最後の 1 件
        assertFalse(index.body().contains("action=\"/passkey/member/delete\""));
        assertRedirect("/passkey", browser.postForm("/passkey/member/delete", Map.of("passkeyCredentialId", ids.getLast().toString())));
        index = browser.get("/passkey");
        assertEquals(200, index.statusCode());
        assertTrue(index.body().contains("最後の 1 件は削除できません"));
        assertEquals(1, credentials().size());
    }

    @Test
    @DisplayName("2 件を同時に削除しても、1 件は残る")
    void deleteTwoAtTheSameTime() throws Exception {
        signUp(browser, authenticator);
        for (int i = 0; i < 10; i++) {
            browser.addPasskey(newAuthenticator(AAGUID.ZERO));
            var accountId = accountId();
            var ids = credentialIds();
            assertEquals(2, ids.size());
            var results = atTheSameTime(
                    () -> passkeyAccountService.deleteCredential(accountId, ids.getFirst()),
                    () -> passkeyAccountService.deleteCredential(accountId, ids.getLast()));
            assertEquals(1, results.stream().filter(r -> r == PasskeyAccountService.DeleteResult.DELETED).count());
            assertEquals(1, results.stream().filter(r -> r == PasskeyAccountService.DeleteResult.LAST_ONE).count());
            assertEquals(1, credentials().size());
        }
    }

    @Test
    @DisplayName("未ログインでは 403、他のアカウントのパスキーは 404 になり、削除されない")
    void deleteOthers() {
        signUp(browser, authenticator);
        var id = credentialIds().getFirst().toString();
        var otherBrowser = newBrowser();
        var stale = otherBrowser.postForm("/passkey/member/delete", Map.of("passkeyCredentialId", id));
        assertEquals(403, stale.statusCode());
        assertTrue(stale.body().contains("画面の表示が古くなっています。画面を開き直してください。"));
        assertTrue(stale.body().contains("href=\"/passkey\""));
        assertEquals(200, otherBrowser.register(newAuthenticator(AAGUID.ZERO), name + "-2").statusCode());
        assertEquals(404, otherBrowser.postForm("/passkey/member/delete", Map.of("passkeyCredentialId", id)).statusCode());
        assertEquals(1, credentials().size());
    }

    // ---- 3-1 案内画面を置く

    @Test
    @DisplayName("未ログインの案内画面には、登録とログインの案内だけが出る")
    void indexPageWithoutLogin() {
        var body = browser.get("/passkey").body();
        assertTrue(body.contains("メールアドレスなどの個人情報は必要ありません"));
        assertEquals(2, count(body, "<code>hints</code> に <code>hybrid</code> を指定します）"), "登録とログイン");
        assertTrue(body.contains(">ニックネーム（1〜30 文字の任意の文字列）</label>"));
        assertTrue(body.contains("data-passkey-register>パスキーとニックネームを登録<"));
        assertTrue(body.contains("data-passkey-login>パスキーでログイン<"));
        assertTrue(body.contains("最後のログインから<span>7</span>日で、アカウントは自動的に削除されます。削除されても、同じ手順で登録し直せます。"));
        assertFalse(body.contains("action=\"/passkey/logout\""));
        // アカウントとパスキーの情報は出ない
        assertFalse(body.contains("ようこそ"));
        assertFalse(body.contains("id=\"logged-in-at\""));
        assertFalse(body.contains("<dt>AAGUID</dt>"));
    }

    // ---- 3-2 ログイン前後の違いを見せる

    @Test
    @DisplayName("ログイン中の案内画面には、アカウントと自分のパスキーの情報が出る")
    void indexPageAfterLogin() {
        signUp(browser, authenticator);
        browser.addPasskey(newAuthenticator(new AAGUID(UNKNOWN)));
        assertEquals(200, newBrowser().register(newAuthenticator(AAGUID.ZERO), name + "-2").statusCode());
        jdbcTemplate.update("update passkey_credential set backup_eligible = true, backup_state = true where passkey_account_id = ? and aaguid = ?::uuid", accountId(), APPLE);
        jdbcTemplate.update("update passkey_account set last_login_at = '2026-01-01T20:00:00Z' where name = ?", name);

        var body = browser.get("/passkey").body();
        assertTrue(body.contains("app-passkey-name\">" + name + "</strong> さん！"));
        assertTrue(body.contains("action=\"/passkey/logout\""));
        // 登録とログインは出ない
        assertFalse(body.contains("パスキーとニックネームを登録"));
        assertFalse(body.contains("data-passkey-login"));
        assertTrue(body.matches("(?s).*id=\"logged-in-at\">\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}<.*"));
        // 日本時間では 1 月 2 日のログインなので、7 日後は 1 月 9 日
        assertTrue(body.contains("id=\"expires-on\">2026/01/09<"));
        // 自分の 2 件だけが、登録した順に出る
        assertEquals(2, count(body, "<dt>AAGUID</dt>"));
        assertTrue(body.indexOf(APPLE) < body.indexOf(UNKNOWN));
        assertTrue(body.contains("app-passkey-authenticator\">Apple パスワード（iCloud キーチェーン）<"));
        assertEquals(1, count(body, "app-passkey-authenticator\">不明（主な製品しか判別できません）<"), "知らない AAGUID");
        assertEquals(1, count(body, "app-passkey-be\">はい（true）<"));
        assertEquals(1, count(body, "app-passkey-be\">いいえ（false）<"));
        assertEquals(1, count(body, "app-passkey-bs\">はい（true）<"));
        assertEquals(1, count(body, "app-passkey-bs\">いいえ（false）<"));
    }

    @Test
    @DisplayName("今回のログインに使ったパスキーにだけ印が付く")
    void usedForLogin() {
        var phone = newAuthenticator(new AAGUID(UNKNOWN));
        signUp(browser, authenticator);
        assertEquals(List.of(true), usedForLogin(browser));
        // 追加しても動かない
        assertEquals(200, browser.addPasskey(phone).statusCode());
        assertEquals(List.of(true, false), usedForLogin(browser));

        // 別のブラウザで別のパスキーを使っても、元の画面の印は変わらない
        var otherBrowser = newBrowser();
        assertEquals(200, otherBrowser.login(phone).statusCode());
        assertEquals(List.of(false, true), usedForLogin(otherBrowser));
        assertEquals(List.of(true, false), usedForLogin(browser));

        // 使ったパスキーを削除すると、どれにも付かない
        var usedId = credentialIds().getFirst().toString();
        assertRedirect("/passkey", browser.postForm("/passkey/member/delete", Map.of("passkeyCredentialId", usedId)));
        assertEquals(List.of(false), usedForLogin(browser));
        assertEquals(List.of(true), usedForLogin(otherBrowser));
    }

    // ---- 3-3 気軽に試せる

    @Test
    @DisplayName("ニックネームの初期値は「動物＋月日」で、認証器に収まる長さ")
    void suggestedName() {
        assertTrue(Pattern.compile("<input class=\"input\" id=\"name\" value=\"\\p{InKatakana}+\\d{4}\"").matcher(browser.get("/passkey").body()).find());

        // どの動物が選ばれても、月日が 4 桁で付き、認証器に切り詰められない長さに収まる
        for (int i = 0; i < 1000; i++) {
            var suggested = PasskeyNicknameSuggester.suggest(LocalDate.of(2026, 1, 5));
            assertTrue(suggested.endsWith("0105"), suggested);
            assertTrue((USER_NAME_PREFIX + suggested).getBytes(UTF_8).length <= 64, suggested);
        }
    }

    @Test
    @DisplayName("ニックネームが空や 31 文字以上なら 400 になり、DB に何も書かない")
    void invalidName() {
        var challenges = countRows("passkey_challenge");
        for (var json : List.of("{}", "{\"name\":null}", "{\"name\":\"\"}", "{\"name\":\"" + "あ".repeat(31) + "\"}")) {
            var response = browser.postJson("/passkey/guest/registration/options", json);
            assertEquals(400, response.statusCode(), json);
            assertTrue(response.body().startsWith("{\"message\":\""), response.body());
        }
        assertEquals(challenges, countRows("passkey_challenge"));
        assertEquals(200, browser.postJson("/passkey/guest/registration/options", "{\"name\":\"" + "あ".repeat(30) + "\"}").statusCode());
    }

    @Test
    @DisplayName("登録のオプションに、設計どおりの値が入る")
    void registrationOptions() {
        var options = browser.registrationOptions(name);
        assertTrue(options.contains("\"name\":\"【検証用・削除可】" + name + "\",\"displayName\":\"【検証用・削除可】" + name + "\""), options);
        assertTrue(options.contains("\"pubKeyCredParams\":[{\"type\":\"public-key\",\"alg\":-7},{\"type\":\"public-key\",\"alg\":-257}]"), options);
        assertTrue(options.contains("\"authenticatorSelection\":{\"residentKey\":\"required\",\"userVerification\":\"required\"}"), options);
        assertTrue(options.contains("\"timeout\":300000"), options);
        assertTrue(options.contains("\"excludeCredentials\":[]"), options);
        assertTrue(options.contains("\"attestation\":\"none\""), options);
        assertFalse(options.contains("hints"), options);
    }

    // ---- 4-1 自分で消せる

    @Test
    @DisplayName("全て削除すると、アカウントが消え、別のブラウザもログアウトする")
    void deleteAll() {
        signUp(browser, authenticator);
        browser.addPasskey(newAuthenticator(AAGUID.ZERO));
        var accountId = accountId();
        // 同じアカウントでログインした別のブラウザ
        var otherBrowser = newBrowser();
        assertEquals(200, otherBrowser.login(authenticator).statusCode());

        assertRedirect("/passkey", browser.postForm("/passkey/delete-all", Map.of()));
        var index = browser.get("/passkey").body();
        assertTrue(index.contains("アカウントを削除しました"));
        assertTrue(index.contains("data-passkey-login"));
        assertEquals(0, countAccounts());
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from passkey_credential where passkey_account_id = ?", Long.class, accountId));

        assertLoggedIn(false, otherBrowser);
        assertFailed(LOGIN_NOT_REGISTERED, browser.login(authenticator));
    }

    @Test
    @DisplayName("アカウントがなくても、全て削除はログアウトだけを行う")
    void deleteAllWithoutAccount() {
        // 未ログイン
        assertRedirect("/passkey", browser.postForm("/passkey/delete-all", Map.of()));
        assertTrue(browser.get("/passkey").body().contains("ログアウトしました"));

        // ログイン中にアカウントが消えた
        signUp(browser, authenticator);
        var csrfToken = browser.csrfToken();
        jdbcTemplate.update("delete from passkey_account where name = ?", name);
        assertRedirect("/passkey", browser.postFormAsync("/passkey/delete-all", csrfToken, Map.of()).join());
        var index = browser.get("/passkey").body();
        assertTrue(index.contains("ログアウトしました"));
        assertTrue(index.contains("data-passkey-login"));
    }

    // ---- 4-2 放っておいても消える

    @Test
    @DisplayName("最後のログインから 7 日を過ぎたアカウントだけが、自動削除で消える")
    void cleanup() {
        signUp(browser, authenticator);
        var accountId = accountId();

        // 登録から 7 日を過ぎていても、その間にログインしていれば消えない
        setLastLoginAt("6 days 23 hours");
        passkeyCleanupTask.cleanup();
        assertEquals(1, countAccounts());
        assertLoggedIn(true, browser);

        setLastLoginAt("7 days 1 minute");
        passkeyCleanupTask.cleanup();
        assertEquals(0, countAccounts());
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from passkey_credential where passkey_account_id = ?", Long.class, accountId));
        assertLoggedIn(false, browser);
        assertFailed(LOGIN_NOT_REGISTERED, browser.login(authenticator));
    }

    // ---- 補助

    private void signUp(PasskeyTestBrowser browser, NoneAttestationAuthenticator authenticator) {
        var response = browser.register(authenticator, name);
        assertEquals(200, response.statusCode(), response.body());
        // 成功するとブラウザは画面を開き直し、通知メッセージを出し終える
        assertLoggedIn(true, browser);
    }

    private static void assertLoggedIn(boolean expected, PasskeyTestBrowser browser) {
        var response = browser.get("/passkey");
        assertEquals(200, response.statusCode());
        assertEquals(expected, response.body().contains("id=\"welcome\""));
        assertEquals(!expected, response.body().contains("data-passkey-login"));
    }

    private void logout(PasskeyTestBrowser browser) {
        assertRedirect("/passkey", browser.postForm("/passkey/logout", Map.of()));
        assertTrue(browser.get("/passkey").body().contains("ログアウトしました"));
    }

    private static void assertFailed(String message, HttpResponse<String> response) {
        assertEquals(400, response.statusCode(), response.body());
        assertEquals("{\"message\":\"" + message + "\"}", response.body());
    }

    private static void assertRedirect(String path, HttpResponse<String> response) {
        assertEquals(302, response.statusCode());
        assertTrue(response.headers().firstValue("Location").orElse("").endsWith(path));
    }

    private static <T> List<T> atTheSameTime(Callable<T> first, Callable<T> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var futures = Stream.of(first, second).map(task -> executor.submit(() -> {
                barrier.await();
                return task.call();
            })).toList();
            return List.of(futures.getFirst().get(), futures.getLast().get());
        }
    }

    /** 一覧のパスキーごとに、今回のログインに使った印があるか */
    private static List<Boolean> usedForLogin(PasskeyTestBrowser browser) {
        var body = browser.get("/passkey").body();
        var boxes = body.split("app-passkey-credential\"", -1);
        return Stream.of(boxes).skip(1).map(box -> box.contains("今回のログインに使用")).toList();
    }

    private static int count(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    private long countRows(String table) {
        return jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
    }

    private long countAccounts() {
        return jdbcTemplate.queryForObject("select count(*) from passkey_account where name = ?", Long.class, name);
    }

    private long accountId() {
        return jdbcTemplate.queryForObject("select passkey_account_id from passkey_account where name = ?", Long.class, name);
    }

    private List<Map<String, Object>> credentials() {
        return jdbcTemplate.queryForList("select * from passkey_credential where passkey_account_id = ? order by passkey_credential_id", accountId());
    }

    private List<Long> credentialIds() {
        return credentials().stream().map(c -> (Long) c.get("passkey_credential_id")).toList();
    }

    private void setLastLoginAt(String ago) {
        jdbcTemplate.update("update passkey_account set last_login_at = now() - ?::interval where name = ?", ago, name);
    }

    private OffsetDateTime lastLoginAt() {
        return jdbcTemplate.queryForObject("select last_login_at from passkey_account where name = ?", OffsetDateTime.class, name);
    }
}
