import { WebPlugin } from '@capacitor/core';

import type { CapacitorTwilioVideoPlugin } from './definitions';

export class CapacitorTwilioVideoWeb
  extends WebPlugin
  implements CapacitorTwilioVideoPlugin
{
  async openRoom(): Promise<void> {
    throw this.unimplemented('Twilio Video is not available on web.');
  }

  async closeRoom(): Promise<void> {
    throw this.unimplemented('Twilio Video is not available on web.');
  }
}
