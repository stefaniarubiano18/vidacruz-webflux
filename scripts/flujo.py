"""Prueba de humo para un entorno de CI vacío con SLA crítico cero."""
import json
import os
import time
from urllib.request import Request, urlopen
from urllib.error import URLError

def api(path, body=None, method=None):
    port = 8080 if path.startswith("/triage") else 8081
    req = Request(f"http://127.0.0.1:{port}{path}",
                  data=json.dumps(body).encode() if body else None,
                  headers={"X-API-Key": os.environ["API_KEY"], "Content-Type":"application/json"},
                  method=method)
    with urlopen(req, timeout=6) as response:
        return json.load(response)

def esperar(test):
    for _ in range(90):
        try:
            if test():
                return
        except (URLError, ConnectionError, TimeoutError):
            pass
        time.sleep(2)
    raise AssertionError(f"No se cumplió la condición {test.__name__}")

esperar(lambda: api("/asistente/estado-urgencias")["CRITICO"] == 0)
esperar(lambda: api("/triage/reportes/operacion?desde=2020-01-01T00:00:00Z&hasta=2100-01-01T00:00:00Z") == [])
paciente = api("/triage/pacientes", {
    "nombreCompleto":"Ejemplo CI","edad":30,"frecuenciaCardiaca":130,
    "presionSistolica":180,"presionDiastolica":110,"spo2":97,"temperatura":36.8,
    "dolor":8,"gcs":15,"quejaPrincipal":"Dolor torácico"})
identificador = paciente["id"]
esperar(lambda: api("/asistente/estado-urgencias")["CRITICO"] == 1)
esperar(lambda: [x["id"] for x in api("/asistente/alertas")] == [identificador])
api(f"/triage/pacientes/{identificador}/estado", {"estado":"ALTA"}, "PATCH")
esperar(lambda: api("/asistente/estado-urgencias")["CRITICO"] == 0)
print("Registro, alerta y alta reflejados en Redis")
