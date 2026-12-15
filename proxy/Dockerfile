# Alternative to Render: run the server anywhere Docker runs (Fly.io, Railway, a VPS).
FROM node:22-alpine
WORKDIR /app
COPY package.json ./
COPY *.js ./
ENV NODE_ENV=production
EXPOSE 8080
USER node
HEALTHCHECK CMD wget -qO- http://127.0.0.1:${PORT:-8080}/health || exit 1
CMD ["node", "server.js"]
