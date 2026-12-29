"""깃허브가 새 이미지를 올린 직후 보내는 배포 신호를 받아 deploy/update.sh 를 돌린다.

서버에서 systemd 서비스로 돈다 (realty-deploy-hook.service). 밖에서는 nginx 의 /hooks/deploy 를 거쳐서만 닿는다.
신호에는 시각과 그 시각을 비밀값으로 서명한 값만 들어 있다. 무엇을 띄울지는 신호가 정하지 못한다:
update.sh 가 늘 하던 대로 검사를 통과한 이미지를 가져올 뿐이라, 신호를 꾸며 보내도 "지금 확인해 보라"는 뜻밖에 없다.
"""

import hashlib
import hmac
import os
import subprocess
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

SECRET = os.environ["DEPLOY_HOOK_SECRET"].encode()
UPDATE_SCRIPT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "update.sh")
UPDATE_LOG = os.path.expanduser("~/realty-update.log")
# Docker 망의 호스트 쪽 주소. 컨테이너(nginx)에서만 닿고 인터넷에서는 닿지 않는다
LISTEN_ADDRESS = ("172.17.0.1", 18099)
# 서명한 시각이 이보다 오래됐으면(초) 받지 않는다. 가로챈 신호를 나중에 다시 보내지 못하게 한다
MAX_AGE_SECONDS = 300


def is_signed(timestamp: str, signature: str) -> bool:
    """시각이 숫자이고 최근이며, 서명이 비밀값으로 만든 것과 같은지 본다."""
    if not (timestamp.isascii() and timestamp.isdigit() and len(timestamp) <= 12):
        return False
    if abs(time.time() - int(timestamp)) > MAX_AGE_SECONDS:
        return False
    expected = hmac.new(SECRET, timestamp.encode(), hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected.encode(), signature.encode())


class Handler(BaseHTTPRequestHandler):
    timeout = 10

    def do_POST(self):
        timestamp = self.headers.get("X-Deploy-Timestamp", "")
        signature = self.headers.get("X-Deploy-Signature", "")
        if self.path != "/hooks/deploy" or not is_signed(timestamp, signature):
            self.answer(403)
            return
        # update.sh 는 nginx 를 다시 띄우기도 하므로 끝나기를 기다리지 않고 바로 답한다
        with open(UPDATE_LOG, "ab") as log:
            subprocess.Popen(["/bin/sh", UPDATE_SCRIPT], stdin=subprocess.DEVNULL, stdout=log, stderr=log, start_new_session=True)
        self.answer(202)

    def answer(self, status: int):
        self.send_response(status)
        self.send_header("Content-Length", "0")
        self.end_headers()


if __name__ == "__main__":
    HTTPServer(LISTEN_ADDRESS, Handler).serve_forever()
