"""Run with Python 2.7 or 3: python diagnose-patch-report.py (no business-data writes)."""
from __future__ import print_function

from contextlib import closing
import getpass
import io
import json
import os
import sys
import subprocess
try:
    from urllib.error import HTTPError
    from urllib.request import Request, urlopen
except ImportError:
    from urllib2 import HTTPError, Request, urlopen
try:
    read_input = raw_input
except NameError:
    read_input = input


def summary(response):
    data = response.get('data')
    return {
        'code': response.get('code'),
        'message': response.get('msg'),
        'data_type': type(data).__name__,
        'data_keys': sorted(data) if isinstance(data, dict) else [],
        'periodTotals': data.get('periodTotals') if isinstance(data, dict) else None,
    }


def main():
    base = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:8080').rstrip('/')
    token = ''
    state = '/home/crm/update/state/current.json'
    if os.path.isfile(state):
        with io.open(state, encoding='utf-8') as stream:
            print('installed_patch:', json.load(stream).get('patchVersion'))
    if sys.platform.startswith('linux'):
        process = subprocess.Popen(['systemctl', 'show', 'crm-backend', '--property=MainPID'],
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        output, _ = process.communicate()
        pid = output.decode().strip().partition('=')[2]
        command = os.path.join('/proc', pid, 'cmdline')
        if pid.isdigit() and os.path.isfile(command):
            with io.open(command, 'rb') as stream:
                arguments = stream.read().decode().split('\0')
            if '-jar' in arguments and arguments.index('-jar') + 1 < len(arguments):
                print('running_jar:', arguments[arguments.index('-jar') + 1])

    def request(path, body=None):
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        data = None if body is None else json.dumps(body).encode('utf-8')
        try:
            with closing(urlopen(Request(base + path, data=data, headers=headers), timeout=120)) as response:
                return json.load(response)
        except HTTPError as error:
            return {'code': error.code, 'msg': 'HTTP request failed'}

    login = request('/login', {'username': read_input('CRM username: ').strip(),
                               'password': getpass.getpass('CRM password (hidden): ')})
    token = login.get('token', '')
    if not token:
        print('Login failed:', json.dumps(login.get('msg', login.get('code'))))
        raise SystemExit(1)
    print('dashboard:', json.dumps(summary(request('/crm/dashboard/patchStats'))))
    departments = request('/crm/departmentReport/departments')
    if departments.get('code') != 200 or not isinstance(departments.get('data'), list):
        print('Departments failed:', json.dumps(summary(departments)))
        raise SystemExit(1)
    for department in departments['data']:
        generated = request('/crm/departmentReport/generate', {'deptId': department['id']})
        generation = generated.get('data') or {}
        if not isinstance(generation, dict) or not generation.get('id'):
            print('generate:', json.dumps(summary(generated)))
            continue
        for attempt in ('fresh', 'cached'):
            response = request('/crm/departmentReport/read/' + generation['id'],
                               {'url': '/crm/dashboard/patchStats', 'params': {}})
            print('department {} {}: {}'.format(department['id'], attempt,
                  json.dumps(summary(response))))


if __name__ == '__main__':
    if '--self-check' in sys.argv:
        assert summary({'code': 200, 'data': {'periodTotals': {'weekShouldPush': 33}}})['periodTotals']['weekShouldPush'] == 33
        assert summary({'code': 200, 'data': {}})['periodTotals'] is None
        assert summary({'code': 500, 'data': 'failed'})['data_keys'] == []
        print('PASS: complete, missing and invalid patch response summaries')
    else:
        main()
