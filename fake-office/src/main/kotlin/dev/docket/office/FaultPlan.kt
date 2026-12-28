package dev.docket.office

/** The faults of one run. The same seed gives the same ones, also when the requests come in another order. */
class FaultPlan(private val seed: Long) : Faults {
    override fun ofSending(lrn: String, attempt: Int): SendFault? = TODO()

    override fun courseOf(lrn: String, copy: Int): Course = TODO()
}
