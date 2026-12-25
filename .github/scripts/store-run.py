#!/usr/bin/env python3
"""Prints a round through the made-up runner's town (backend/.../uitest/StoreTown.kt) as "lat,lng lat,lng …", for the
simulator to run along while the stores' pictures are taken. The account is test data of the UI test server."""
import json
import urllib.request

API = "http://localhost:8080/api/v1"


def call(method, path, body=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None if body is None else json.dumps(body).encode()
    with urllib.request.urlopen(urllib.request.Request(API + path, data, headers, method=method), timeout=90) as answer:
        return json.loads(answer.read())


def points(line):
    """Google's encoded polyline, as the app's map gets it."""
    values, value, shift = [], 0, 0
    for char in line:
        bits = ord(char) - 63
        value |= (bits & 31) << shift
        shift += 5
        if bits < 32:
            values.append(~(value >> 1) if value & 1 else value >> 1)
            value = shift = 0
    lat = lng = 0
    for north, east in zip(values[::2], values[1::2]):
        lat, lng = lat + north, lng + east
        yield lat / 1e5, lng / 1e5


token = call("POST", "/auth/login", {"email": "robin@fitplatform.test", "password": "smoke-test-password"})["accessToken"]
route = call("GET", "/streets/routes?meters=7000&loose=true", token=token)["routes"][0]
print(" ".join(f"{lat:.5f},{lng:.5f}" for lat, lng in points(route["line"])))
