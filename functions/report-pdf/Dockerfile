FROM public.ecr.aws/lambda/nodejs:22
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --fetch-retries=5
COPY index.mjs ./
CMD ["index.handler"]
