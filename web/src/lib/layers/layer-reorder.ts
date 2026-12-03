import type {
  DefaultStatePatch,
  DefaultStateType,
  Layer,
  LayerGroup,
} from '@/types/map.types'
import { isTemplateId } from '@/lib/layers/default-layer-state'
import { isVirtualLayerId } from '@/lib/layers/saved-places-layers'

export interface ReorderUpdate {
  id: string
  order: number
  groupId?: string | null
}

export interface ReorderStateUpdate {
  templateId: string
  type: DefaultStateType
  patch: DefaultStatePatch
}

export interface ReorderPlan {
  /** Rows the user owns, sent to the server in one request. */
  userUpdates: ReorderUpdate[]
  /** Default templates, whose position lives in the user's sidecar state. */
  stateUpdates: ReorderStateUpdate[]
  /** The owned rows again, by kind, for the optimistic local write. */
  ownedMoves: Array<{ id: string; kind: 'layer' | 'group'; order: number }>
}

/**
 * Work out what a drop under `parentGroupId` (null for the top level) changes.
 * An item's index in `items` becomes its order.
 */
export function planReorder(
  items: (Layer | LayerGroup)[],
  parentGroupId: string | null,
): ReorderPlan {
  const plan: ReorderPlan = { userUpdates: [], stateUpdates: [], ownedMoves: [] }

  items.forEach((item, index) => {
    const isLayer = 'groupId' in item
    // Virtual entries have no server row; the projection fixes their position.
    if (isVirtualLayerId(item.id)) return
    if (isTemplateId(item.id)) {
      plan.stateUpdates.push({
        templateId: item.id,
        type: isLayer ? 'layer' : 'group',
        patch: isLayer
          ? { order: index, groupId: parentGroupId }
          : { order: index, parentGroupId },
      })
    } else if (isLayer) {
      plan.ownedMoves.push({ id: item.id, kind: 'layer', order: index })
      plan.userUpdates.push({ id: item.id, order: index, groupId: parentGroupId })
    } else {
      plan.ownedMoves.push({ id: item.id, kind: 'group', order: index })
      plan.userUpdates.push({ id: item.id, order: index })
    }
  })

  return plan
}
