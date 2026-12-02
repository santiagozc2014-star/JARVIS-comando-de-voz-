FROM node:22-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY package.json ./
COPY src ./src
COPY scripts ./scripts
EXPOSE 8080
USER node
CMD ["npm", "start"]
