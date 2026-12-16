"""Small JSON API used by the Android activity.

The Android layer deliberately stays thin: all broker selection, legal wording,
request state transitions, reply classification, form checks and mail handling
are delegated to the upstream f*ck_data_brokers package.
"""

import json
import os

from fuck_data_brokers import addresses, clock, commands, formcheck, inbound, laws, mailsettings, person, replies, records, roster, storage, tracker


def _payload(value):
    if not value:
        return {}
    if isinstance(value, dict):
        return value
    try:
        return json.loads(str(value))
    except (TypeError, ValueError):
        return {}


def _date(timestamp):
    return clock.day(timestamp) if timestamp else ''


def _dashboard(state):
    status = tracker.status(state)
    profile = state.get('profile') or {}
    try:
        mail = mailsettings.load(profile) if profile else {}
    except Exception:
        mail = {}
    return {
        'version': '1.0.0',
        'profile': profile,
        'status': status,
        'mail_configured': bool(mail),
        'avoid_apps': bool(state.get('avoid_apps')),
        'business': bool(state.get('business')),
        'places': [{'key': key, 'label': value[0], 'law': value[1]} for key, value in laws.PLACES.items()],
    }


def _broker_status(state, key):
    requests = [r for r in state.get('requests', {}).values() if r.get('broker') == key]
    if not requests:
        return 'Not asked yet'
    shown = tracker.request_states(state)
    return shown.get(requests[-1]['ref'], requests[-1].get('state', ''))


def _broker_rows(state, query='', limit=80):
    query = str(query or '').strip().lower()
    rows = []
    for key, broker in sorted((state.get('brokers') or {}).items(), key=lambda item: str(item[1].get('name', '')).lower()):
        name = str(broker.get('name', ''))
        if query and query not in name.lower() and query not in str(broker.get('email', '')).lower():
            continue
        rows.append({
            'key': key,
            'name': name,
            'email': broker.get('email', ''),
            'website': broker.get('website', ''),
            'rights_url': broker.get('rights_url', ''),
            'form_url': addresses.form_url(broker),
            'business': bool(broker.get('business')),
            'app': roster.is_app(key),
            'status': _broker_status(state, key),
        })
        if len(rows) >= int(limit or 80):
            break
    return rows


def _request_rows(state):
    shown = tracker.request_states(state)
    rows = []
    for ref, request in sorted(state.get('requests', {}).items(), key=lambda item: item[1].get('sent_at') or 0, reverse=True):
        broker = state.get('brokers', {}).get(request.get('broker'), {})
        rows.append({
            'ref': ref,
            'broker_key': request.get('broker', ''),
            'broker': broker.get('name', request.get('broker', '')),
            'email': broker.get('email', ''),
            'website': broker.get('website', ''),
            'form_url': formcheck.request_form(state, request),
            'state': request.get('state', ''),
            'status': shown.get(ref, request.get('state', '')),
            'via': request.get('via', 'email'),
            'subject': request.get('subject', ''),
            'body': request.get('body', ''),
            'sent': _date(request.get('sent_at', 0)),
            'due': _date(request.get('due_at', 0)),
            'log': request.get('log', [])[-5:],
            'answers': request.get('answers', []),
        })
    return rows


def _forms(state):
    return [row for row in _request_rows(state) if row['via'] == 'form' or row['state'] in ('form', 'form_blocked')]


def _save(state):
    storage.save(state)
    return _dashboard(state)


def _require_profile(state):
    return person.need_profile(state)


def _configure_mail(state, data):
    profile = _require_profile(state)
    transport = str(data.get('transport') or 'smtp').lower()
    if transport != 'smtp':
        raise ValueError('The Android mail screen currently configures encrypted SMTP/IMAP. Gmail/Graph OAuth can still be used through the manual email handoff.')
    smtp = str(data.get('smtp_server') or '').strip()
    imap = str(data.get('imap_server') or '').strip()
    if not smtp:
        raise ValueError('Enter an SMTP host and port.')
    if not imap:
        imap = mailsettings.reading_server(smtp.split(':', 1)[0])
    settings = {
        'email': profile['email'],
        'transport': 'smtp',
        'SMTP': {'server': smtp, 'security': str(data.get('smtp_security') or 'starttls'), 'user': str(data.get('smtp_user') or profile['email']).strip()},
        'IMAP': {'server': imap, 'security': str(data.get('imap_security') or 'ssl'), 'user': str(data.get('imap_user') or profile['email']).strip()},
        'ca': '',
    }
    mailsettings.endpoint(profile, 'SMTP', settings, {})
    mailsettings.endpoint(profile, 'IMAP', settings, {})
    mailsettings.save(settings)
    return _save(state)


def handle(action, raw='{}'):
    """Run one mobile action and return a JSON object.

    Mutating calls are serialized with the same lock as the upstream CLI so a
    scheduled run and a foreground action cannot overwrite each other's state.
    """
    data = _payload(raw)
    action = str(action or '').strip()
    try:
        with storage.one_at_a_time():
            state = storage.load()

            if action in ('bootstrap', 'dashboard'):
                return json.dumps(_dashboard(state), ensure_ascii=False)

            if action == 'profile_save':
                old = state.get('profile') or {}
                profile = person.set_profile(
                    state,
                    data.get('name', old.get('name', '')),
                    data.get('email', old.get('email', '')),
                    data.get('city', old.get('city', '')),
                    data.get('region', old.get('region', '')),
                    data.get('country', old.get('country', '')),
                    data.get('place', old.get('place', 'other')),
                    data.get('email2', old.get('email2', '')),
                    bool(data.get('reply_only', old.get('reply_only', False))),
                    data.get('alias_domain', old.get('alias_domain', '')),
                )
                rewritten = tracker.redraft(state)
                result = _save(state)
                result.update({'profile': profile, 'rewritten': rewritten})
                return json.dumps(result, ensure_ascii=False)

            if action == 'refresh':
                result = roster.load_brokers(state)
                response = _save(state)
                response['refresh'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'search_brokers':
                return json.dumps({'brokers': _broker_rows(state, data.get('query', ''), data.get('limit', 80)), 'status': tracker.status(state)}, ensure_ascii=False)

            if action == 'prepare_letters':
                _require_profile(state)
                created = tracker.prepare(state, int(data.get('limit', 20)), data.get('match', ''), False, bool(data.get('everything', False)))
                response = _save(state)
                response['created'] = [{'ref': r['ref'], 'broker': state['brokers'][r['broker']]['name'], 'subject': r['subject'], 'via': r.get('via', 'email')} for r in created]
                return json.dumps(response, ensure_ascii=False)

            if action == 'prepare_forms':
                _require_profile(state)
                created = tracker.prepare_forms(state, int(data.get('limit', 10)), data.get('match', ''))
                response = _save(state)
                response['created'] = [{'ref': r['ref'], 'broker': state['brokers'][r['broker']]['name']} for r in created]
                return json.dumps(response, ensure_ascii=False)

            if action in ('requests', 'list_requests'):
                return json.dumps({'requests': _request_rows(state), 'status': tracker.status(state)}, ensure_ascii=False)

            if action == 'forms':
                return json.dumps({'forms': _forms(state), 'status': tracker.status(state)}, ensure_ascii=False)

            if action == 'mark_sent':
                refs = data.get('refs', [])
                if isinstance(refs, str):
                    refs = [refs]
                done = tracker.record_sent(state, refs)
                response = _save(state)
                response['done'] = done
                return json.dumps(response, ensure_ascii=False)

            if action == 'send':
                _require_profile(state)
                done = tracker.send_all(state, int(data.get('limit', 20)), str(data.get('password') or ''))
                response = _save(state)
                response['done'] = done
                return json.dumps(response, ensure_ascii=False)

            if action == 'inbox':
                _require_profile(state)
                missing = []
                found = inbound.inbox(state, password=str(data.get('password') or ''), missing=missing)
                response = _save(state)
                response.update({'found': found, 'missing': missing})
                return json.dumps(response, ensure_ascii=False)

            if action == 'reply':
                _require_profile(state)
                result = replies.read_reply(state, data.get('ref', ''), data.get('text', ''))
                response = _save(state)
                response['reply'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'chase':
                _require_profile(state)
                result = tracker.chase(state)
                response = _save(state)
                response['chase'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'routine':
                _require_profile(state)
                result = tracker.routine(state, int(data.get('limit', 20)), False, False)
                response = _save(state)
                response['routine'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'auto_run':
                _require_profile(state)
                limit = max(1, min(int(data.get('limit', 20)), 100))
                password = str(data.get('password') or '')
                result = {'notes': []}
                if data.get('read', False):
                    missing = []
                    found = inbound.inbox(state, password=password, missing=missing)
                    result['notes'].append(str(len(found)) + ' new replies read from your mailbox.')
                    if missing:
                        result['notes'].append(inbound.MISSING_FOLDERS + ', '.join(missing))
                routine = tracker.routine(state, limit, False, False)
                for key, value in routine.items():
                    if key == 'notes':
                        result['notes'].extend(value)
                    else:
                        result[key] = value
                result['sent'] = tracker.send_all(state, limit, password) if data.get('send', True) else []
                response = _save(state)
                response['routine'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'form_check':
                result = formcheck.form_check(state, data.get('ref', ''), data.get('url', ''))
                response = _save(state)
                response['form_check'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'form_problem':
                result = tracker.form_problem(state, data.get('ref', ''), data.get('reason', 'broken'))
                response = _save(state)
                response['form_problem'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'noid':
                result = tracker.form_demands_id(state, data.get('ref', ''))
                response = _save(state)
                response['noid'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'toggle_business':
                result = roster.business(state, bool(data.get('on')))
                response = _save(state)
                response['business'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'toggle_apps':
                result = roster.app_policy(state, bool(data.get('avoid')))
                response = _save(state)
                response['apps'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'add_broker':
                key = roster.add_broker(state, data.get('name', ''), data.get('email', ''), data.get('website', ''))
                response = _save(state)
                response['added'] = key
                return json.dumps(response, ensure_ascii=False)

            if action == 'skip':
                result = roster.skip_brokers(state, data.get('query', ''), bool(data.get('undo')))
                response = _save(state)
                response['skip'] = result
                return json.dumps(response, ensure_ascii=False)

            if action == 'more':
                _require_profile(state)
                return json.dumps({'items': person.more(state)}, ensure_ascii=False)

            if action == 'password_check':
                password = str(data.get('password') or '')
                count = commands.times_leaked(password) if password else 0
                return json.dumps({'count': count, 'verdict': commands.verdict(count) if password else 'Nothing checked.'}, ensure_ascii=False)

            if action == 'configure_mail':
                return json.dumps(_configure_mail(state, data), ensure_ascii=False)

            raise ValueError('Unknown Android action: ' + action)
    except Exception as problem:
        return json.dumps({'error': str(problem) or type(problem).__name__}, ensure_ascii=False)
