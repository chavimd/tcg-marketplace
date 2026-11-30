FROM python:3.12-alpine
RUN apk add --no-cache postgresql-client
WORKDIR /app
COPY importar.py /app/importar.py
ENV PYTHONUNBUFFERED=1 CATALOGO_DATOS=/datos
ENTRYPOINT ["python", "/app/importar.py"]
CMD ["todos"]
