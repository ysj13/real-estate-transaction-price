# 화면을 빌드해 nginx 이미지에 담는다. nginx 설정은 담지 않고 띄울 때 deploy/nginx 에서 읽는다.

# 1단계: 화면 파일을 만든다
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# 네이버 지도 키는 .env.local 에서 읽혀 화면 파일 안에 들어간다 (브라우저에 보이는 값이다)
RUN npm run build

# 2단계: 만든 파일만 nginx 에 담는다
FROM nginx:1.30.9-alpine
COPY --from=build /app/dist /usr/share/nginx/html
