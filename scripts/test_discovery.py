"""Read-only checks for a running DistrictX API with the M3 demo seed."""
from datetime import datetime
import json
from os import environ
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import urlopen
from zoneinfo import ZoneInfo

base = environ.get("API_URL", "http://127.0.0.1:8080") + "/api/v1/discovery/"


def fetch(path, **params):
    with urlopen(base + path + "?" + urlencode(params), timeout=10) as response:
        return json.load(response)


def search(**params):
    return fetch("listings", **params)["items"]


def check():
    options = fetch("options")
    assert len(options["cities"]) == 20 and len(options["categories"]) == 4
    demo_cities = {'delhi','noida','greater-noida','gurugram','mumbai','bengaluru','hyderabad','pune','kolkata','lucknow'}
    for city in options["cities"]:
        cards = search(city=city["code"])
        if city['code'] not in demo_cities:
            assert cards == [], 'Directory-only cities must not invent demo inventory'
            continue
        assert len(cards) == 8 and all(c["city"] == city["label"] and c["mode"] == "DEMO" for c in cards)
        assert {c["category"] for c in cards} == {o["code"] for o in options["categories"]}
    assert {c["title"] for c in search(q="signal yard")} == {"After Hours", "Electric Avenue"}
    assert len(search(q="bandra", city="mumbai")) == 8
    assert len(search(q="frame assembly")) == 2
    assert [c["title"] for c in search(category="SPORTS", maxPrice=0)] == ["Half Court Sundays"]
    assert search(q="unlisted-title") == []
    assert not search(date="2000-01-01")
    movies = search(category="MOVIES", language="Hindi")
    assert len(movies) == 1
    day = datetime.fromisoformat(movies[0]["startsAt"].replace("Z","+00:00")).astimezone(ZoneInfo("Asia/Kolkata")).date()
    assert movies[0]["id"] in [c["id"] for c in search(date=day)]
    near = search(lat=28.549, lon=77.204, radiusKm=1, sort="distance")
    assert near and all(c["distanceKm"] <= 1 for c in near)
    assert not search(lat=0, lon=0, radiusKm=1)
    prices = [c["price"] for c in search(sort="price")]
    assert prices == sorted(prices)
    first = fetch("listings", size=4)
    second = fetch("listings", size=4, page=1)
    assert first["hasMore"] and not second["hasMore"]
    assert not {c["id"] for c in first["items"]}.intersection(c["id"] for c in second["items"])
    for params in [{"size":0},{"page":-1},{"sort":"unknown"},{"lat":10},{"radiusKm":1},{"lat":91,"lon":0}]:
        try:
            search(**params)
        except HTTPError as exc:
            assert exc.code == 400
        else:
            raise AssertionError(params)
    print("Discovery passed: 20 city choices, demo inventory in 10, four categories, filters, search, distance and pagination.")


if __name__ == "__main__":
    check()
