FROM ollama/ollama:latest AS source
FROM ubuntu:24.04
COPY --from=source /usr/bin/ollama /usr/bin/ollama
COPY --from=source /usr/lib/ollama/libggml*.so* /usr/lib/ollama/
COPY --from=source /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/
COPY models /root/.ollama/models
COPY --from=source /usr/lib/ollama/llama-server /usr/lib/ollama/libllama* /usr/lib/ollama/libmtmd* /usr/lib/ollama/libgomp* /usr/lib/ollama/*LICENSE /usr/lib/ollama/
ENV OLLAMA_HOST=0.0.0.0:11434 OLLAMA_NUM_PARALLEL=1 OLLAMA_CONTEXT_LENGTH=2048
ENTRYPOINT ["/usr/bin/ollama","serve"]
