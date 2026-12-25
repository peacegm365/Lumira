(function () {
    if (window.top !== window || location.origin !== 'https://www.douyin.com' || window.__duanshipinAuth) return;
    window.__duanshipinAuth = {state: 'loading', tries: 0};
    const status = window.__duanshipinAuth;
    const qrOnly = __QR_ONLY__;
    function mount() {
        if (!window.webpackChunkdouyin_web || !window.douyinPanel) {
            if (++status.tries < 120) setTimeout(mount, 500);
            else { status.state = 'error'; status.message = '官网登录组件未加载完成，请刷新'; }
            return;
        }
        let require;
        window.webpackChunkdouyin_web.push([['duanshipin_auth_' + Date.now()], {}, function (runtime) { require = runtime; }]);
        let login;
        try { login = require(86304); }
        catch (_) { status.state = 'error'; status.message = '官网登录组件已变化，请刷新后重试'; return; }
        Promise.all([
            login.HJ({success: function () { status.state = 'complete'; }, enterMethod: 'web_login'}),
            login.Pn()
        ]).then(function (parts) {
            const config = parts[0];
            const OfficialLogin = parts[1].default;
            let viewport = document.querySelector('meta[name="viewport"]');
            if (!viewport) { viewport = document.createElement('meta'); viewport.name = 'viewport'; document.head.appendChild(viewport); }
            viewport.content = 'width=device-width, initial-scale=1, maximum-scale=5';
            const style = document.createElement('style');
            style.textContent = `
                html, body { min-width: 0 !important; width: 100% !important; height: 100% !important; margin: 0 !important; }
                #duanshipin-official-auth { position: fixed; inset: 0; z-index: 100000; overflow-x: hidden; overflow-y: auto;
                    -webkit-overflow-scrolling: touch; overscroll-behavior: contain; touch-action: pan-y pinch-zoom;
                    background: #fff; color: #161823; padding: 20px 12px 40px; box-sizing: border-box; }
                #duanshipin-official-auth #douyin-login-new-id,
                #duanshipin-official-auth #douyin_login_comp_single_panel,
                #duanshipin-official-auth #douyin_login_comp_tab_panel,
                #duanshipin-official-auth #douyin_login_comp_flat_panel {
                    position: relative !important; inset: auto !important; top: auto !important; left: auto !important;
                    transform: none !important; width: 100% !important; max-width: 420px !important; min-width: 0 !important;
                    height: auto !important; min-height: 0 !important; max-height: none !important; margin: 0 auto !important; overflow: visible !important; }
                #duanshipin-official-auth #douyin_login_comp_scan_code_qrcode {
                    display: block !important; margin-left: auto !important; margin-right: auto !important;
                    float: none !important; text-align: center !important; }
                #duanshipin-official-auth #douyin_login_comp_scan_code_qrcode img,
                #duanshipin-official-auth #douyin_login_comp_scan_code_qrcode canvas {
                    display: block !important; margin-left: auto !important; margin-right: auto !important; }
                body > [id^="login-full-panel"] { display: none !important; }
                #duanshipin-official-auth input { font-size: 16px !important; max-width: 100%; }
            `;
            document.head.appendChild(style);
            const host = document.createElement('main');
            host.id = 'duanshipin-official-auth';
            host.setAttribute('aria-label', '抖音官方登录');
            document.body.appendChild(host);
            // The QR image, refresh, polling, challenge UI and redirects all belong to the official SDK.
            config.loginPanelType = qrOnly ? 'single' : 'flat';
            config.isH5 = false;
            config.loginType = qrOnly ? ['LOGIN_SCAN_CODE'] : ['LOGIN_MOBILE_CODE', 'LOGIN_ACCOUNT_PWD', 'LOGIN_SCAN_CODE'];
            config.bgImg = '';
            config.showClose = false;
            config.isShowOtherLogin = false;
            config.success = function () { status.state = 'complete'; };
            const instance = new OfficialLogin(config);
            instance.init(host);
            window.__duanshipinOfficialLogin = instance;
            if (!qrOnly) { status.state = 'ready'; return; }
            status.state = 'waiting-qr';
            status.message = '正在获取官方二维码…';
            const deadline = Date.now() + 60000;
            function checkQr() {
                if (status.state === 'complete') return;
                const node = host.querySelector('#douyin_login_comp_scan_code_qrcode');
                const image = node && (node.tagName === 'IMG' ? node : node.querySelector('img'));
                if (image && image.complete && image.naturalWidth >= 160 && image.naturalHeight >= 160) {
                    const bounds = image.getBoundingClientRect();
                    const computed = getComputedStyle(image);
                    if (bounds.width > 0 && bounds.height > 0 && computed.display !== 'none' &&
                        computed.visibility !== 'hidden' && Number(computed.opacity) > 0) {
                        status.state = 'ready'; status.message = ''; return;
                    }
                }
                if (Date.now() >= deadline) {
                    status.state = 'error';
                    status.message = '官网未返回可显示的二维码，请刷新；如页面出现安全验证，请先完成验证。';
                    return;
                }
                setTimeout(checkQr, 500);
            }
            checkQr();
        }).catch(function () { status.state = 'error'; status.message = '官网登录组件加载失败，请刷新'; });
    }
    mount();
})();
