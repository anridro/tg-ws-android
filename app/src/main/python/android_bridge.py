import logging
import re
def run(secret):
    if not re.fullmatch(r'[0-9a-f]{32}', secret):
        raise ValueError('Invalid secret')
    from proxy.config import proxy_config
    from proxy.tg_ws_proxy import run_proxy
    logging.getLogger().setLevel(logging.WARNING)
    proxy_config.host = '127.0.0.1'
    proxy_config.port = 1443
    proxy_config.secret = secret
    proxy_config.fallback_cfproxy = True
    proxy_config.disable_secure = False
    run_proxy()
