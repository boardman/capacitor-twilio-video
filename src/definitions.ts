import type { PluginListenerHandle } from '@capacitor/core';

export interface TwilioVideoConfig {
  primaryColor?: string;
  secondaryColor?: string;
}

export type TwilioVideoEventName =
  | 'OPENED'
  | 'CONNECTED'
  | 'CONNECT_FAILURE'
  | 'DISCONNECTED'
  | 'DISCONNECTED_WITH_ERROR'
  | 'RECONNECTING'
  | 'RECONNECTED'
  | 'PARTICIPANT_CONNECTED'
  | 'PARTICIPANT_DISCONNECTED'
  | 'HANG_UP'
  | 'CLOSED'
  | 'PERMISSIONS_REQUIRED';

export interface TwilioVideoEvent {
  event: TwilioVideoEventName;
  data?: Record<string, unknown>;
}

export interface CapacitorTwilioVideoPlugin {
  openRoom(options: {
    token: string;
    roomName: string;
    config?: TwilioVideoConfig;
  }): Promise<void>;

  closeRoom(): Promise<void>;

  addListener(
    eventName: 'roomEvent',
    listener: (event: TwilioVideoEvent) => void,
  ): Promise<PluginListenerHandle>;

  removeAllListeners(): Promise<void>;
}
