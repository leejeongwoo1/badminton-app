#!/usr/bin/env bash
# 운영 서버 켜기/끄기 (상용화 전: 개발할 때만 켠다). docs/배포.md
#   ./fly.sh on      켜고 헬스 체크가 통과할 때까지 기다림
#   ./fly.sh off     끄기 (요청이 와도, main에 머지해 배포돼도 꺼진 채로 있음)
#   ./fly.sh status  상태 보기
set -euo pipefail
APP=badminton-match-api
URL=https://$APP.fly.dev/actuator/health

machines() { fly machines list -a "$APP" --json | python3 -c 'import sys,json; print(" ".join(m["id"] for m in json.load(sys.stdin)))'; }
states() { fly machines list -a "$APP" --json | python3 -c 'import sys,json; [print(m["id"], m["state"]) for m in json.load(sys.stdin)]'; }

case "${1:-status}" in
  on)
    for m in $(machines); do fly machine start "$m" -a "$APP" >/dev/null; done
    echo "켜는 중..."
    for _ in $(seq 1 45); do
      if curl -fs -m 5 "$URL" >/dev/null 2>&1; then echo "켜짐: https://$APP.fly.dev"; exit 0; fi
      sleep 2
    done
    echo "90초 안에 헬스 체크가 통과하지 않았어요. 로그 확인: fly logs -a $APP --no-tail" >&2
    echo "(서버를 1주일 넘게 꺼 두면 Supabase 무료 DB가 일시 정지될 수 있어요 → Supabase 대시보드에서 Restore)" >&2
    exit 1 ;;
  off)
    for m in $(machines); do fly machine stop "$m" -a "$APP" >/dev/null; done
    states; echo "꺼짐" ;;
  status)
    states ;;
  *)
    echo "사용법: $0 on|off|status" >&2; exit 2 ;;
esac
