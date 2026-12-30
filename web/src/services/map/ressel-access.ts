import { readonly } from 'vue'
import { askForRessel, resselOffered } from '@/lib/map/ressel/load-ressel'

/** Anyone can use the engine when this installation provides its module. */
export function useResselAccess() {
  void askForRessel()
  return readonly(resselOffered)
}
