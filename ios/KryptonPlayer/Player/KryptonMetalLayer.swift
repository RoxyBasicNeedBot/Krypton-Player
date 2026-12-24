import Foundation
import QuartzCore
import UIKit

/// CAMetalLayer subclass incorporating MoltenVK presentation stability and
/// main-thread EDR HDR activation guards calibrated for MPVKit on iOS.
final class KryptonMetalLayer: CAMetalLayer {
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set {
            // MoltenVK may transiently write 1x1 to force completion, causing flicker.
            if Int(newValue.width) > 1 && Int(newValue.height) > 1 {
                super.drawableSize = newValue
            }
        }
    }

    override var wantsExtendedDynamicRangeContent: Bool {
        get { super.wantsExtendedDynamicRangeContent }
        set {
            if Thread.isMainThread {
                super.wantsExtendedDynamicRangeContent = newValue
            } else {
                DispatchQueue.main.sync {
                    super.wantsExtendedDynamicRangeContent = newValue
                }
            }
        }
    }
}
