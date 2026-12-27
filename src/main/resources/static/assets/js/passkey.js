// パスキー（WebAuthn）の登録、追加、ログイン
//   いずれも「サーバーからオプションをもらう」→「ブラウザが認証器を呼ぶ」→「結果をサーバーへ送る」の順に進む
App.Passkey = {}

App.Passkey.meta = function(name) {
    return document.querySelector('meta[name=' + name + ']').content
}

// サーバーが返したエラー。message をそのまま画面に出す
App.Passkey.ServerError = class extends Error {}

App.Passkey.post = async function(url, body) {
    const response = await fetch(url, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
            'Accept': 'application/json',
            [App.Passkey.meta('app-csrf-header')]: App.Passkey.meta('app-csrf-token')
        },
        // PublicKeyCredential は toJSON() を持つので、そのまま JSON にできる
        body: JSON.stringify(body)
    })
    // 別のタブでログインやログアウトをした、セッションが切れたなど、画面とサーバーの状態が違う
    if (response.status === 403) {
        throw new App.Passkey.ServerError(App.Passkey.meta('app-stale-page'))
    }
    const json = await response.json()
    if (!response.ok) {
        throw new App.Passkey.ServerError(json.message || '')
    }
    return json
}

// ボタンの隣の「QR コードを使って…」にチェックがあるか
// スマホやタブレットではチェックボックスを隠しているので、常に使わない（passkey.css と同じ条件）
App.Passkey.usesQr = function(button) {
    const checkbox = button.closest('.app-passkey-action').querySelector('input[type=checkbox]')
    return checkbox.checked && !matchMedia('(pointer: coarse)').matches
}

// hints を付けると、対応するブラウザは QR コードを先に出す。対応しないブラウザは無視する
App.Passkey.addHints = function(options, usesQr) {
    return usesQr ? {...options, hints: ['hybrid']} : options
}

// 登録とパスキーの追加。url と、オプションをもらうときに送る body だけが違う
App.Passkey.create = async function(url, body, usesQr) {
    const json = await App.Passkey.post(url + '/options', body)
    const options = PublicKeyCredential.parseCreationOptionsFromJSON(json)
    const credential = await navigator.credentials.create({publicKey: App.Passkey.addHints(options, usesQr)})
    return App.Passkey.post(url, credential)
}

App.Passkey.login = async function(usesQr) {
    const json = await App.Passkey.post('/passkey/guest/authentication/options', {})
    const options = PublicKeyCredential.parseRequestOptionsFromJSON(json)
    const credential = await navigator.credentials.get({publicKey: App.Passkey.addHints(options, usesQr)})
    return App.Passkey.post('/passkey/guest/authentication', credential)
}

// 画面を移らずに、その場へエラーを出す。見た目は layout/notification.html と同じ
App.Passkey.showError = function(message) {
    document.querySelectorAll('.app-notification').forEach(el => el.remove())
    const notification = document.createElement('div')
    notification.className = 'notification is-light app-notification is-danger'
    notification.setAttribute('role', 'alert')
    const text = document.createElement('span')
    text.textContent = message
    const close = document.createElement('button')
    close.className = 'delete'
    close.addEventListener('click', () => notification.remove())
    notification.append(text, close)
    document.body.append(notification)
    window.scrollTo(0, 0)
}

// 成功したらサーバーが指定した画面へ移る。失敗したらその場にエラーを出す。取り消したときは何もしない
App.Passkey.run = async function(button, failedMessage, action) {
    // 途中でもう一度押せないようにする
    button.disabled = true
    try {
        const result = await action()
        location.href = result.redirectUrl
    } catch (e) {
        button.disabled = false
        console.warn(e)
        // 利用者が取り消した。時間切れも同じ例外になり、区別できない
        if (e.name === 'NotAllowedError') return
        // 追加しようとした先に、登録済みのパスキーがある（excludeCredentials に当たった）
        if (e.name === 'InvalidStateError') {
            App.Passkey.showError(App.Passkey.meta('app-already-registered'))
            return
        }
        const message = e instanceof App.Passkey.ServerError ? e.message : ''
        App.Passkey.showError(message || failedMessage)
    }
}

window.addEventListener('load', () => {
    document.querySelectorAll('[data-passkey-register]').forEach(button => {
        button.addEventListener('click', event => {
            event.preventDefault()
            if (!button.form.reportValidity()) return
            const body = {name: button.form.querySelector('#name').value}
            App.Passkey.run(button, App.Passkey.meta('app-registration-failed'), () => App.Passkey.create('/passkey/guest/registration', body, App.Passkey.usesQr(button)))
        })
    })
    document.querySelectorAll('[data-passkey-add]').forEach(button => {
        button.addEventListener('click', () => {
            App.Passkey.run(button, App.Passkey.meta('app-registration-failed'), () => App.Passkey.create('/passkey/member/add', {}, App.Passkey.usesQr(button)))
        })
    })
    document.querySelectorAll('[data-passkey-login]').forEach(button => {
        button.addEventListener('click', () => {
            App.Passkey.run(button, App.Passkey.meta('app-login-failed'), () => App.Passkey.login(App.Passkey.usesQr(button)))
        })
    })
    // 確認ダイアログ
    document.querySelectorAll('form[data-confirm]').forEach(form => {
        form.addEventListener('submit', event => {
            if (!confirm(form.dataset.confirm)) {
                event.preventDefault()
            }
        })
    })
})
