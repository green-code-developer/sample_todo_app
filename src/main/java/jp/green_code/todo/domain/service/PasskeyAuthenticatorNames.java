package jp.green_code.todo.domain.service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static java.util.Map.entry;

/**
 * AAGUID（認証器の種類を表す ID）と製品名の対応。主な製品だけを載せる
 * AAGUID は検証していない申告値なので、画面に目安として出すときだけ使う
 *
 * 出典: https://github.com/passkeydeveloper/passkey-authenticator-aaguids （2026-12-17 に確認）
 */
public class PasskeyAuthenticatorNames {

    private static final Map<UUID, String> NAMES = Map.ofEntries(
            entry(UUID.fromString("fbfc3007-154e-4ecc-8c0b-6e020557d7bd"), "Apple パスワード（iCloud キーチェーン）"),
            entry(UUID.fromString("ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4"), "Google パスワード マネージャー"),
            entry(UUID.fromString("53414d53-554e-4700-0000-000000000000"), "Samsung Pass"),
            entry(UUID.fromString("08987058-cadc-4b81-b6e1-30de50dcbe96"), "Windows Hello"),
            entry(UUID.fromString("9ddd1817-af5a-4672-a2b9-3e3dd95000a9"), "Windows Hello"),
            entry(UUID.fromString("6028b017-b1d4-4c02-b4b3-afcdafc96bb2"), "Windows Hello"),
            entry(UUID.fromString("d3452668-01fd-4c12-926c-83a4204853aa"), "Microsoft パスワード マネージャー"),
            entry(UUID.fromString("adce0002-35bc-c60a-648b-0b25f1f05503"), "Chrome（Mac）"),
            entry(UUID.fromString("771b48fd-d3d4-4f74-9232-fc157ab0507a"), "Edge（Mac）"),
            entry(UUID.fromString("bada5566-a7aa-401f-bd96-45619a55120d"), "1Password"),
            entry(UUID.fromString("d548826e-79b4-db40-a3d8-11116f7e8349"), "Bitwarden")
    );

    private PasskeyAuthenticatorNames() {
    }

    public static Optional<String> find(UUID aaguid) {
        return Optional.ofNullable(NAMES.get(aaguid));
    }
}
