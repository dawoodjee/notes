import { ERASING } from './files.web';
import { changes, notify } from './pictures.web';
import { watch } from './watch';

const refresh = () => changes.dispatchEvent(new Event('refresh'));

export function watchImages(user: string | null) {
  return watch(user, {
    durable: false, refresh, notify,
    async exclusive(pass) { await navigator.locks.request('notes-image-transfer', pass); },
    connect(schedule, stop) {
      const channel = new BroadcastChannel('notes-images');
      channel.onmessage = ({ data }) => data === ERASING ? stop() : refresh();
      window.addEventListener('online', schedule);
      return {
        broadcast: () => channel.postMessage('refresh'),
        close() {
          channel.close();
          window.removeEventListener('online', schedule);
        },
      };
    },
  });
}
