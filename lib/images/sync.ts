import { Alert, AppState } from 'react-native';
import { imageCarrier, onErase, picturesModule } from './files';
import { imageText } from './strings';
import { watch } from './watch';
import { listenForPictures } from './pictures';

let lastPass = Promise.resolve();

export function watchImages(user: string | null) {
  if (!picturesModule) return;
  return watch(user, {
    durable: true, carrier: imageCarrier,
    refresh: () => picturesModule.refresh(),
    notify: message => Alert.alert(imageText.image, message),
    exclusive(pass) {
      const next = lastPass.then(pass);
      lastPass = next.catch(() => {});
      return next;
    },
    connect(schedule, stop) {
      const listener = listenForPictures();
      const foreground = AppState.addEventListener('change', state => {
        if (state === 'active') { picturesModule.refresh(); schedule(); }
      });
      onErase.add(stop);
      return {
        broadcast() {},
        close() {
          onErase.delete(stop);
          listener.remove();
          foreground.remove();
        },
      };
    },
  });
}
