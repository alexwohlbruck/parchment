FROM postgres:18.7-alpine3.25

RUN apk add --no-cache age=~1.4 rclone=~1.76 jq=~1.8 curl

ENV RCLONE_CONFIG=/dev/null
COPY backup.sh schedule.sh store /usr/local/bin/

USER postgres
ENTRYPOINT ["schedule.sh"]
