"""Run dart tool/maple_tools.dart > build/maple-tools.json before testing."""
import importlib.util
import json
from pathlib import Path
import shutil
import tempfile
import unittest
from unittest.mock import Mock

class TestLink(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        folder = Path(tmp.name)
        here = Path(__file__).resolve().parent
        shutil.copyfile(here.parent / 'build/maple-tools.json', folder / 'maple-tools.json')
        file = folder / 'maple_link.py'
        shutil.copyfile(here / 'maple_link.py', file)
        spec = importlib.util.spec_from_file_location('maple_link', file)
        self.module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(self.module)
        self.link = self.module.Link()

    def test_disconnect_recovery(self):
        self.link.post = Mock(side_effect=TimeoutError())
        self.link.probe()
        self.assertEqual(len(self.link.listing()),17)
        self.assertIn('get_execution_history', [t['name'] for t in self.link.listing()])
        self.assertIn('[disconnected]',self.link.listing()[0]['description'])
        self.assertIn('[DISCONNECTED]', str(self.link.call({'name':'tap'})))
        self.assertIn('[UNKNOWN_TOOL]', str(self.link.call({'name':'missing'})))
        self.link.post = Mock(side_effect=[{'result':{}},{'result':{'tools':[{'name':'device_status'}]}}])
        self.link.call({'name':'reconnect'})
        self.assertEqual(self.link.status()['state'],'connected')
        self.assertIn('[DISABLED]', str(self.link.call({'name':'tap'})))
        self.assertEqual(self.link.post.call_count,2)

    def test_gesture_never_retried(self):
        self.link.transition('connected',live=['tap'])
        self.link.post = Mock(side_effect=ConnectionResetError())
        result=self.link.call({'name':'tap'})
        self.assertTrue(result['isError'])
        self.assertEqual(self.link.post.call_count,1)
        self.assertEqual(self.link.status()['state'],'disconnected')

    def test_window_error_does_not_drop_session(self):
        self.link.transition('connected',live=['screenshot'])
        for message in ['Window changed','[WINDOW_CHANGED] changed','[WINDOW_BLOCKED]','[SCENE_BLOCKED]','[CAPTURE_FAILED]']:
            result=self.module.text_result(message,True)
            self.link.post=Mock(return_value={'result':result})
            reply=self.link.call({'name':'screenshot'})
            self.assertFalse(reply['isError'])
            state=json.loads(reply['content'][0]['text'])
            self.assertNotIn('error',state)
            self.assertFalse(state['ok'])
            self.assertFalse(state['performed'])
            self.assertEqual(state['phone'],'connected')
            self.assertEqual(self.link.post.call_count,1)
        self.assertEqual(self.link.status()['state'],'connected')

    def test_only_known_outcomes_are_wrapped(self):
        for msg in ('[DISCONNECTED]','[AUTH]','unknown failure'):
            failure=self.module.text_result(msg,True)
            self.assertIs(self.module.phone_result('screenshot',failure),failure)
        success={'content':[{'type':'image','data':'AA=='}]}
        self.assertIs(self.module.phone_result('screenshot',success),success)
        stale=self.module.text_result('Refresh screenshot',True)
        response=self.module.phone_result('tap',stale)
        self.assertEqual(json.loads(response['content'][0]['text'])['code'],'STALE_FRAME')
        self.assertIs(self.module.phone_result('run_skill',stale),stale)

if __name__=='__main__':
    unittest.main()
