import { registerRealtimeHandlers } from '@/services/realtime/realtime-events'
import { useSubscriptionService } from '@/services/subscription.service'

registerRealtimeHandlers('subscription', {
  'subscription:updated': () => {
    void useSubscriptionService().refreshStatus()
  },
  'realtime:reconnected': () => {
    void useSubscriptionService().refreshStatus()
  },
})
