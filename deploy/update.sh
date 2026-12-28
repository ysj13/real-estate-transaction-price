#!/bin/sh
# 서버에서 새 이미지를 가져와 다시 띄운다. cron 이 몇 분마다 부른다 (바뀐 것이 없으면 아무 일도 하지 않는다).
# 이미지는 깃허브가 검사를 통과한 커밋으로 만들어 올린 것이다 (.github/workflows/ci.yml).
# 설정 파일(compose, nginx)은 그 이미지를 만든 커밋의 것으로 맞춘다. 그래서 검사를 통과하지 못한 커밋은 서버에 반영되지 않는다.
set -eu
cd "$(dirname "$0")/.."

compose() {
  docker compose -f docker-compose.yml -f docker-compose.server.yml --profile app --profile monitoring "$@"
}

# 한 번에 하나만 돈다. 앞의 것이 아직 돌고 있으면 이번은 건너뛴다
exec 9> /tmp/realty-update.lock
flock -n 9 || exit 0

compose pull --quiet backend web

# 가져온 이미지를 만든 커밋 (깃허브가 이미지에 적어 둔다)
revision_of() {
  docker image inspect --format '{{ index .Config.Labels "org.opencontainers.image.revision" }}' "$(compose config --images | grep "/$1:")"
}
revision=$(revision_of backend)
if [ -z "$revision" ]; then
  echo "$(date '+%F %T') 이미지에 만든 커밋이 적혀 있지 않아 멈춘다" >&2
  exit 1
fi
# 깃허브가 백엔드를 올리고 화면을 올리는 사이라면 두 이미지의 커밋이 다르다. 이번은 건너뛰고 다음에 맞춘다
[ "$(revision_of web)" = "$revision" ] || exit 0

if [ "$(git rev-parse HEAD)" != "$revision" ]; then
  git fetch --quiet origin main
  # 서버에서 고친 파일이 있으면 여기서 멈춘다 (덮어쓰지 않는다)
  git merge --quiet --ff-only "$revision"
fi

# 이미지나 설정이 바뀐 컨테이너만 다시 만든다. DB 스키마는 백엔드가 뜨면서 맞춘다 (Flyway)
# 서버에서는 이미지를 만들지 않는다. 받은 이미지가 없으면 여기서 오류로 멈춘다
compose up -d --no-build --remove-orphans
# 쓰지 않게 된 옛 이미지를 지운다 (그냥 두면 디스크가 찬다)
docker image prune --force > /dev/null
