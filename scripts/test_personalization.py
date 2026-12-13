"""Private recommendations and saves against an isolated migrated database."""
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness
from test_customer_utils import customer_tools


def check(port, mail):
    api, sql, customer = customer_tools(port, mail)
    favourites = '/me/favourites'
    picks = '/me/recommendations'
    api(favourites, 401)
    api(picks, 401)
    alice, bob = customer('picks-a@example.test'), customer('picks-b@example.test')
    api(picks+'?city=unknown', 400, token=alice)
    api('/me', 204, 'PUT', dict(displayName='Viewer', category='MOVIES',
                                favouriteCities=['delhi'], marketing=False), alice)
    cards = api(picks, token=alice)
    assert 0 < len(cards) <= 12
    top = cards[0]
    assert top['citySlug']=='delhi' and top['category']=='MOVIES' and len(top['reasons'])>=2, top
    assert all(c['available'] and c['mode']=='DEMO' and c['startsAt'] for c in cards)
    assert api(picks+'?city=chennai', token=alice)==[]
    local = api(picks+'?city=pune', token=alice)
    assert local and all(c['citySlug']=='pune' for c in local)
    row = favourites+'/'+str(top['id'])
    with ThreadPoolExecutor(2) as pool:
        list(pool.map(lambda _: api(row,204,'POST',token=alice),range(2)))
    assert api(row,token=alice)['saved'] and len(api(favourites,token=alice))==1
    assert not api(row,token=bob)['saved'] and not api(favourites,token=bob)
    api(row,204,'DELETE',token=bob)
    assert api(row,token=alice)['saved']
    sql(f"update listing set mode='PARTNER' where id={top['id']}")
    api(row,404,'POST',token=alice)
    assert not api(favourites,token=alice)
    assert all(c['id']!=top['id'] for c in api(picks,token=alice))
    api(row,204,'DELETE',token=alice)
    assert sql('select count(*) from saved_listing')=='0'
    print('Passed preference ranking, city filters, owner isolation, concurrent saves and partner exclusion.')


if __name__ == '__main__':
    harness.main(check)
